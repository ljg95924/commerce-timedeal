package com.timedeal.api.order;

import com.timedeal.common.order.OrderStatus;

public record OrderResponse(String orderId, String status) {

    public static OrderResponse pending(String orderId) {
        return new OrderResponse(orderId, OrderStatus.PENDING.name());
    }
}
