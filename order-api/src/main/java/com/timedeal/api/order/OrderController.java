package com.timedeal.api.order;

import com.timedeal.api.support.UserId;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping("/deals/{dealId}/orders")
    @ResponseStatus(HttpStatus.CREATED)
    public OrderResponse order(@PathVariable long dealId, @UserId long userId) {
        return OrderResponse.from(orderService.order(dealId, userId));
    }
}
