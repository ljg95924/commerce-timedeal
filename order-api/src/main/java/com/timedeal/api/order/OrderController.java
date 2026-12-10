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

    /** 202: 접수만 됐고 아직 확정 전이다. 확정 여부는 주문 ID로 나중에 조회한다. */
    @PostMapping("/deals/{dealId}/orders")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public OrderResponse order(@PathVariable long dealId, @UserId long userId) {
        return OrderResponse.pending(orderService.order(dealId, userId));
    }
}
