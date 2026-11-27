package com.rbdip.bookstore.order;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class OrderConfirmationListener {
    private static final Logger LOGGER = LoggerFactory.getLogger(OrderConfirmationListener.class);

    @TransactionalEventListener
    public void confirm(OrderPlaced event) {
        if (LOGGER.isInfoEnabled()) {
            LOGGER.info("[email] Dear {}, your order #{} for {} has been placed.",
                    event.customerName(), event.orderId(), event.total());
        }
    }
}
