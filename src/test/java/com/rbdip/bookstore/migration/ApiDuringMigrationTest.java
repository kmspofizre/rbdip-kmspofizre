package com.rbdip.bookstore.migration;

import static org.assertj.core.api.Assertions.assertThat;

import com.rbdip.bookstore.BookstoreApplication;
import com.rbdip.bookstore.order.CreateOrderRequest;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Real HTTP reads and writes continue while contract runs against the same database. */
@Testcontainers
class ApiDuringMigrationTest {
    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Test
    void apiKeepsServingOrdersWhileLegacyNameIsRemoved() throws Exception {
        flyway("4").migrate();
        try (var application = new SpringApplicationBuilder(BookstoreApplication.class).run(
                "--server.port=0",
                "--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                "--spring.datasource.username=" + POSTGRES.getUsername(),
                "--spring.datasource.password=" + POSTGRES.getPassword(),
                "--spring.flyway.enabled=false",
                "--spring.jpa.properties.hibernate.generate_statistics=false",
                "--logging.level.root=WARN")) {
            var context = (ServletWebServerApplicationContext) application;
            String base = "http://localhost:" + context.getWebServer().getPort();
            var client = new TestRestTemplate(new RestTemplateBuilder()
                    .setConnectTimeout(Duration.ofSeconds(5)).setReadTimeout(Duration.ofSeconds(10)));
            var product = client.postForEntity(base + "/products", Map.of("name", "Live book", "price", "10"), Map.class);
            assertThat(product.getStatusCode()).isEqualTo(HttpStatus.CREATED);
            long productId = ((Number) product.getBody().get("id")).longValue();
            var request = new CreateOrderRequest("Live Customer", "Live Address", null, "vip", null,
                    List.of(new CreateOrderRequest.Item(productId, 2)));
            assertThat(client.postForEntity(base + "/orders", request, Map.class).getStatusCode())
                    .isEqualTo(HttpStatus.CREATED);
            var jdbc = application.getBean(JdbcTemplate.class);
            assertThat(jdbc.queryForObject("SELECT full_name FROM customers", String.class)).isEqualTo("Live Customer");
            runLoadDuringContract(client, base, request);
            assertThat(jdbc.queryForList("SELECT column_name FROM information_schema.columns "
                    + "WHERE table_name='customers'", String.class)).doesNotContain("full_name");
            assertThat(jdbc.queryForObject("SELECT count(*) FROM orders", Integer.class)).isGreaterThan(1);
        }
    }

    private void runLoadDuringContract(TestRestTemplate client, String base, CreateOrderRequest request) throws Exception {
        AtomicBoolean running = new AtomicBoolean(true);
        AtomicInteger reads = new AtomicInteger();
        AtomicInteger writes = new AtomicInteger();
        List<Throwable> failures = new CopyOnWriteArrayList<>();
        CountDownLatch started = new CountDownLatch(4);
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            for (int worker = 0; worker < 4; worker++) {
                boolean writer = worker == 0;
                pool.submit(() -> {
                    while (running.get()) {
                        try {
                            if (writer) {
                                assertThat(client.postForEntity(base + "/orders", request, Map.class).getStatusCode())
                                        .isEqualTo(HttpStatus.CREATED);
                                writes.incrementAndGet();
                            } else {
                                var response = client.getForEntity(base + "/orders", List.class);
                                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
                                assertThat(response.getBody()).isNotEmpty();
                                Map<?, ?> order = (Map<?, ?>) response.getBody().get(0);
                                assertThat(order.get("customerFullName")).isEqualTo("Live Customer");
                                assertThat((List<?>) order.get("items")).hasSize(1);
                                reads.incrementAndGet();
                            }
                            started.countDown();
                        } catch (Throwable error) {
                            failures.add(error);
                            running.set(false);
                        }
                    }
                });
            }
            assertThat(started.await(15, TimeUnit.SECONDS)).as("HTTP workload started").isTrue();
            awaitProgress(reads, writes, 10, 3, failures);
            flyway(null).migrate();
            int readsAfterMigration = reads.get();
            int writesAfterMigration = writes.get();
            awaitProgress(reads, writes, readsAfterMigration + 20, writesAfterMigration + 5, failures);
        } finally {
            running.set(false);
            pool.shutdown();
            assertThat(pool.awaitTermination(15, TimeUnit.SECONDS)).as("all HTTP workers stopped").isTrue();
        }
        assertThat(failures).as("HTTP errors across contract").isEmpty();
        assertThat(reads.get()).isGreaterThanOrEqualTo(30);
        assertThat(writes.get()).isGreaterThanOrEqualTo(8);
    }

    private void awaitProgress(AtomicInteger reads, AtomicInteger writes, int minReads, int minWrites,
            List<Throwable> failures) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        while ((reads.get() < minReads || writes.get() < minWrites) && failures.isEmpty()
                && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        assertThat(failures).isEmpty();
        assertThat(reads.get()).isGreaterThanOrEqualTo(minReads);
        assertThat(writes.get()).isGreaterThanOrEqualTo(minWrites);
    }

    private Flyway flyway(String target) {
        var config = Flyway.configure().dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        if (target != null) {
            config.target(target);
        }
        return config.load();
    }
}
