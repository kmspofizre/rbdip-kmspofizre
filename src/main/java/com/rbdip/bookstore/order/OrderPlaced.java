package com.rbdip.bookstore.order;

import java.math.BigDecimal;

public record OrderPlaced(String customerName, Long orderId, BigDecimal total) {
}
