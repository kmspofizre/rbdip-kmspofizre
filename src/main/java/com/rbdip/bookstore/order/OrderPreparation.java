package com.rbdip.bookstore.order;

import com.rbdip.bookstore.product.Product;
import com.rbdip.bookstore.product.ProductRepository;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class OrderPreparation {
    private final ProductRepository productRepository;
    private final PricingCalculator pricingCalculator;

    public OrderPreparation(ProductRepository productRepository, PricingCalculator pricingCalculator) {
        this.productRepository = productRepository;
        this.pricingCalculator = pricingCalculator;
    }

    public BigDecimal populate(Order order, CreateOrderRequest request) {
        List<PricingCalculator.LineItem> lines = request.items().stream()
                .map(item -> addItem(order, item)).toList();
        return pricingCalculator.calculateOrderTotal(lines, request.customerType(), request.couponCode());
    }

    private PricingCalculator.LineItem addItem(Order order, CreateOrderRequest.Item item) {
        if (item == null || item.productId() == null) {
            throw new IllegalArgumentException("productId is required");
        }
        Product product = productRepository.findById(item.productId())
                .orElseThrow(() -> new IllegalArgumentException("product " + item.productId() + " not found"));
        int quantity = item.quantity() == null ? 1 : item.quantity();
        if (quantity <= 0) {
            throw new IllegalArgumentException("quantity must be positive");
        }
        order.addItem(product, quantity);
        return new PricingCalculator.LineItem(product.getPrice(), quantity);
    }
}
