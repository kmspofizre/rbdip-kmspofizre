package com.rbdip.bookstore.purchase;

/** Public contract; consumers do not depend on order persistence. */
public interface PurchaseHistory {
    boolean hasPurchased(String customerName, Long productId);
}
