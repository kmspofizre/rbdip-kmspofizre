package com.rbdip.bookstore;

import static org.assertj.core.api.Assertions.assertThat;

import com.rbdip.bookstore.order.CreateOrderRequest;
import com.rbdip.bookstore.reference.AbstractIntegrationTest;
import com.rbdip.bookstore.review.ReviewRepository;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

class ApiIntegrationTest extends AbstractIntegrationTest {
    @Autowired
    private ReviewRepository reviews;

    @Test
    void normalizesCustomersAndPreservesEveryOrderLine() {
        long first = product("First", "12.34");
        long second = product("Second", "20.00");
        var request = request("Ivan Petrov", "Address", List.of(
                new CreateOrderRequest.Item(first, null), new CreateOrderRequest.Item(second, 3)));
        for (int n = 0; n < 2; n++) {
            assertThat(restTemplate.postForEntity("/orders", request, Map.class).getStatusCode())
                    .isEqualTo(HttpStatus.CREATED);
        }
        var response = restTemplate.getForEntity("/orders", List.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).hasSize(2);
        for (Object value : response.getBody()) {
            Map<?, ?> order = (Map<?, ?>) value;
            assertThat(order.get("customerFullName")).isEqualTo("Ivan Petrov");
            assertThat((List<?>) order.get("items")).usingRecursiveComparison().ignoringCollectionOrder().isEqualTo(List.of(
                    Map.of("productName", "First", "quantity", 1),
                    Map.of("productName", "Second", "quantity", 3)));
        }
        assertThat(count("customers")).isEqualTo(1);
        assertThat(count("order_items")).isEqualTo(4);
        assertThat(jdbcTemplate.queryForObject("SELECT count(DISTINCT product_id) FROM order_items", Integer.class))
                .isEqualTo(2);
    }

    @Test
    void rejectsInvalidOrdersWithoutLeavingPartialData() {
        long id = product("Book", "5.00");
        List<CreateOrderRequest.Item> valid = List.of(new CreateOrderRequest.Item(id, 1));
        List<CreateOrderRequest> invalid = List.of(
                request(null, "Address", valid), request(" ", "Address", valid),
                request("Name", null, valid), request("Name", " ", valid),
                request("Name", "Address", null), request("Name", "Address", List.of()),
                request("Name", "Address", List.of(new CreateOrderRequest.Item(id, 0))),
                request("Name", "Address", List.of(new CreateOrderRequest.Item(id, -1))),
                request("Name", "Address", List.of(new CreateOrderRequest.Item(null, 1))),
                request("Name", "Address", Arrays.asList((CreateOrderRequest.Item) null)),
                request("Name", "Address", List.of(new CreateOrderRequest.Item(id, 1),
                        new CreateOrderRequest.Item(Long.MAX_VALUE, 1))));
        for (var request : invalid) {
            assertThat(restTemplate.postForEntity("/orders", request, Map.class).getStatusCode())
                    .as("invalid request: %s", request).isEqualTo(HttpStatus.BAD_REQUEST);
        }
        assertThat(count("orders")).isZero();
        assertThat(count("order_items")).isZero();
        assertThat(count("customers")).isZero();
    }

    @Test
    void reviewsUsePurchaseContractForTheSpecificCustomerAndProduct() {
        long purchased = product("Bought", "25.00");
        long other = product("Not bought", "30.00");
        restTemplate.postForEntity("/orders", request("Anna", "Address",
                List.of(new CreateOrderRequest.Item(purchased, 1))), Map.class);
        long verified = review(purchased, Map.of("authorName", "Anna", "rating", 5, "comment", "Useful"));
        long stranger = review(purchased, Map.of("authorName", "Other", "rating", 4));
        long differentProduct = review(other, Map.of("authorName", "Anna", "rating", 3));
        long anonymous = review(purchased, Map.of("rating", 2));
        assertThat(reviews.findById(verified).orElseThrow().isVerifiedPurchase()).isTrue();
        for (long id : new long[]{stranger, differentProduct, anonymous}) {
            assertThat(reviews.findById(id).orElseThrow().isVerifiedPurchase()).isFalse();
        }
        var response = restTemplate.getForEntity("/products/" + purchased + "/reviews", List.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).hasSize(3);
        assertThat(response.getBody()).contains(Map.of("authorName", "anonymous", "rating", 2, "comment", ""));
    }

    @Test
    void listsProductsAndEmptyOrders() {
        assertThat(restTemplate.getForEntity("/orders", List.class).getBody()).isEmpty();
        long id = product("Title", "7.25");
        assertThat(restTemplate.getForEntity("/products", List.class).getBody())
                .containsExactly(Map.of("id", (int) id, "name", "Title", "price", "7.25"));
    }

    private long product(String name, String price) {
        var response = restTemplate.postForEntity("/products",
                Map.of("name", name, "price", new BigDecimal(price), "description", "Test book"), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return ((Number) response.getBody().get("id")).longValue();
    }

    private long review(long productId, Map<String, Object> body) {
        var response = restTemplate.postForEntity("/products/" + productId + "/reviews", body, Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return ((Number) response.getBody().get("id")).longValue();
    }

    private int count(String table) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }

    private CreateOrderRequest request(String name, String address, List<CreateOrderRequest.Item> items) {
        return new CreateOrderRequest(name, address, null, null, null, items);
    }
}
