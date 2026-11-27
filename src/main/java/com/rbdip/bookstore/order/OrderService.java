package com.rbdip.bookstore.order;

import com.rbdip.bookstore.customer.Customer;
import com.rbdip.bookstore.customer.CustomerService;
import java.math.BigDecimal;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderService {
    private final OrderValidator validator;
    private final CustomerService customerService;
    private final OrderPreparation preparation;
    private final OrderRepository orderRepository;
    private final ApplicationEventPublisher events;

    public OrderService(OrderValidator validator, CustomerService customerService,
            OrderPreparation preparation, OrderRepository orderRepository, ApplicationEventPublisher events) {
        this.validator = validator;
        this.customerService = customerService;
        this.preparation = preparation;
        this.orderRepository = orderRepository;
        this.events = events;
    }

    @Transactional
    public Order createOrder(CreateOrderRequest request) {
        validator.validate(request);
        Customer customer = customerService.findOrCreate(
                request.customerFullName(), request.customerAddress(), request.customerPhone());
        Order order = new Order(customer);
        BigDecimal total = preparation.populate(order, request);
        Order saved = orderRepository.save(order);
        events.publishEvent(new OrderPlaced(request.customerFullName(), saved.getId(), total));
        return saved;
    }
}
