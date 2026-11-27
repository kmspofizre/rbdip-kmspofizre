package com.rbdip.bookstore.customer;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CustomerTest {
    @ParameterizedTest
    @ValueSource(strings = {"Ivan Petrov", "Иванов Иван Иванович", "Cher", " Anna", "Anna ", "Anna  Smith", "李"})
    void nameSplitPreservesThePublicName(String fullName) {
        Customer customer = new Customer(fullName, "Address", "+123");
        assertThat(customer.getFullName()).isEqualTo(fullName);
        assertThat(customer.getAddress()).isEqualTo("Address");
        assertThat(customer.getPhone()).isEqualTo("+123");
    }
}
