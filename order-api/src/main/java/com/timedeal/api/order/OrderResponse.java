package com.timedeal.api.order;

import com.timedeal.common.order.Order;

public record OrderResponse(String orderId, String status) {

    public static OrderResponse from(Order order) {
        return new OrderResponse(order.getId(), order.getStatus().name());
    }
}
