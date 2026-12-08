package com.platform.supply.entities.order;

import java.util.UUID;

public class OrderNotPendingException extends RuntimeException {

    public OrderNotPendingException(UUID orderId, OrderStatus status) {
        super("Order %s is already %s and cannot be decided again".formatted(orderId, status));
    }
}
