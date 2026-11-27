package com.rbdip.bookstore.migration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
class MigrationDataTest {
    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");
    private PGSimpleDataSource source;
    private JdbcTemplate jdbc;

    @BeforeEach
    void resetIsolatedDatabase() {
        source = new PGSimpleDataSource();
        source.setUrl(POSTGRES.getJdbcUrl());
        source.setUser(POSTGRES.getUsername());
        source.setPassword(POSTGRES.getPassword());
        jdbc = new JdbcTemplate(source);
        Flyway.configure().dataSource(source).cleanDisabled(false).load().clean();
    }

    @Test
    void normalizationPreservesOrdersAndRecoversMissingProducts() {
        migrate("1");
        jdbc.update("INSERT INTO products(name,price) VALUES ('Known',10),('Known',10)");
        jdbc.update("INSERT INTO orders(customer_full_name,customer_address) VALUES ('Anna','Home'),('Anna','Home')");
        jdbc.update("INSERT INTO order_items(order_id,product_name,product_price,quantity) "
                + "VALUES (1,'Known',10,2),(2,'Removed',15,3),(2,'Known',12,1)");
        migrate("2");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM customers", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(DISTINCT customer_id) FROM orders", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForList("SELECT p.name || ':' || p.price || ':' || i.quantity "
                + "FROM order_items i JOIN products p ON p.id=i.product_id ORDER BY i.id", String.class))
                .containsExactly("Known:10.00:2", "Removed:15.00:3", "Known:12.00:1");
        assertThat(jdbc.queryForObject("SELECT product_id FROM order_items WHERE id=1", Long.class)).isEqualTo(1L);
        assertThatThrownBy(() -> jdbc.update("UPDATE order_items SET product_id=9999 WHERE id=1"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE orders SET customer_id=9999 WHERE id=1"))
                .isInstanceOf(DataIntegrityViolationException.class);
        migrate(null);
        assertThat(jdbc.queryForObject("SELECT first_name FROM customers", String.class)).isEqualTo("Anna");
    }

    @Test
    void oldAndNewWritersRemainSynchronizedUntilContract() {
        migrate("2");
        jdbc.update("INSERT INTO customers(full_name) VALUES ('Before Backfill')");
        migrate("3");
        // An old application can update unrelated fields before backfill completes.
        jdbc.update("UPDATE customers SET address='Updated' WHERE id=1");
        jdbc.update("INSERT INTO customers(full_name) VALUES ('Legacy User')");
        jdbc.update("INSERT INTO customers(first_name,last_name) VALUES ('Modern','User')");
        assertName(1, "Before Backfill", "Before", "Backfill");
        assertName(2, "Legacy User", "Legacy", "User");
        assertName(3, "Modern User", "Modern", "User");
        jdbc.update("UPDATE customers SET full_name='Renamed Old User' WHERE id=2");
        assertName(2, "Renamed Old User", "Renamed", "Old User");
        jdbc.update("UPDATE customers SET first_name='Renamed',last_name='New User' WHERE id=3");
        assertName(3, "Renamed New User", "Renamed", "New User");
        migrate("4");
        jdbc.update("INSERT INTO customers(full_name) VALUES ('Cher')");
        assertName(4, "Cher", "Cher", "");
        migrate(null);
        jdbc.update("INSERT INTO customers(first_name,last_name) VALUES ('After','Contract')");
        assertThat(jdbc.queryForList("SELECT column_name FROM information_schema.columns "
                + "WHERE table_name='customers'", String.class)).doesNotContain("full_name");
    }

    @Test
    void backfillPreservesSingleNamesUnicodeAndWhitespace() {
        migrate("2");
        List<String> names = List.of("Cher", "Иванов Иван Иванович", " Anna", "Anna ", "Anna  Smith", "李");
        names.forEach(name -> jdbc.update("INSERT INTO customers(full_name) VALUES (?)", name));
        migrate("4");
        assertThat(jdbc.queryForList("SELECT CASE WHEN last_name='' THEN first_name "
                + "ELSE first_name || ' ' || last_name END FROM customers ORDER BY id", String.class))
                .containsExactlyElementsOf(names);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM customers WHERE first_name IS NULL OR last_name IS NULL",
                Integer.class)).isZero();
    }

    private void assertName(long id, String full, String first, String last) {
        var row = jdbc.queryForMap("SELECT full_name,first_name,last_name FROM customers WHERE id=?", id);
        assertThat(row).containsEntry("full_name", full).containsEntry("first_name", first).containsEntry("last_name", last);
    }

    private void migrate(String target) {
        var config = Flyway.configure().dataSource(source);
        if (target != null) {
            config.target(target);
        }
        config.load().migrate();
    }
}
