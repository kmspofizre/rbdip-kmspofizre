package com.rbdip.bookstore.order;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderItemRepository extends JpaRepository<OrderItem, Long> {
    @Query("select count(i) > 0 from OrderItem i join i.order o join o.customer c "
            + "where i.product.id = :productId and "
            + "(case when c.lastName = '' then c.firstName "
            + "else concat(c.firstName, ' ', c.lastName) end) = :customerName")
    boolean wasPurchased(@Param("customerName") String customerName, @Param("productId") Long productId);
}
