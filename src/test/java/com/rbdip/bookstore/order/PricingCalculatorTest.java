package com.rbdip.bookstore.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PricingCalculatorTest {

    private final PricingCalculator calculator = new PricingCalculator();

    @ParameterizedTest
    @CsvSource({
        "10, 2, regular, NONE, 20.00",
        "10, 10, regular, NONE, 100.00",
        "10, 11, regular, NONE, 104.50",
        "100, 1, vip, NONE, 90.00",
        "100, 1, wholesale, NONE, 85.00",
        "100, 1, unknown, NONE, 100.00",
        "100, 1, VIP, NONE, 100.00",
        "100, 1, regular, SAVE10, 90.00",
        "100, 1, regular, SAVE20PERCENT, 80.00",
        "100, 1, regular, save10, 100.00",
        "5, 1, regular, SAVE10, 0.00",
        "10, 1, regular, SAVE10, 0.00",
        "11, 1, regular, SAVE10, 1.00",
        "-10, 1, regular, NONE, 0.00",
        "10, -1, regular, NONE, 0.00",
        "10, 0, regular, NONE, 0.00",
        "0, 2, regular, NONE, 0.00",
        "1000, 1, regular, NONE, 1000.00",
        "1000.01, 1, regular, NONE, 980.01",
        "999.99, 1, regular, NONE, 999.99",
        "1010, 1, regular, SAVE10, 1000.00",
        "1250, 1, regular, SAVE20PERCENT, 1000.00",
        "200, 11, vip, SAVE10, 1833.58",
        "200, 11, wholesale, SAVE20PERCENT, 1392.78",
        "0.005, 1, regular, NONE, 0.01",
        "0.004, 1, regular, NONE, 0.00"
    })
    void preservesDiscountBoundariesAndOrder(
            String price, int quantity, String type, String coupon, String expected) {
        BigDecimal actual = calculator.calculateOrderTotal(
                List.of(new PricingCalculator.LineItem(new BigDecimal(price), quantity)), type, coupon);
        assertThat(actual).isEqualTo(new BigDecimal(expected));
    }

    @Test
    void handlesAbsentOptionalValuesAndEmptyBasket() {
        assertThat(calculator.calculateOrderTotal(List.of(), null, null)).isEqualTo(new BigDecimal("0.00"));
        assertThat(calculator.calculateOrderTotal(
                List.of(new PricingCalculator.LineItem(new BigDecimal("12.34"), 1)), null, null))
                .isEqualTo(new BigDecimal("12.34"));
    }

    @Test
    void appliesQuantityDiscountPerLineAndRoundsOnlyTheFinalTotal() {
        assertThat(calculator.calculateOrderTotal(List.of(
                new PricingCalculator.LineItem(new BigDecimal("10"), 11),
                new PricingCalculator.LineItem(new BigDecimal("20"), 10)), "regular", null))
                .isEqualTo(new BigDecimal("304.50"));
        assertThat(calculator.calculateOrderTotal(List.of(
                new PricingCalculator.LineItem(new BigDecimal("0.004"), 1),
                new PricingCalculator.LineItem(new BigDecimal("0.004"), 1)), "regular", null))
                .isEqualTo(new BigDecimal("0.01"));
    }
}
