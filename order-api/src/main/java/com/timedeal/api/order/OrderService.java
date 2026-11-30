package com.timedeal.api.order;

import com.timedeal.api.stock.StockStrategy;
import com.timedeal.api.support.ErrorCode;
import com.timedeal.api.support.TimedealException;
import com.timedeal.common.order.Order;
import com.timedeal.common.order.OrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

@Service
public class OrderService {

    private final StockStrategy stockStrategy;
    private final OrderRepository orderRepository;
    private final Clock clock;

    public OrderService(StockStrategy stockStrategy, OrderRepository orderRepository, Clock clock) {
        this.stockStrategy = stockStrategy;
        this.orderRepository = orderRepository;
        this.clock = clock;
    }

    @Transactional
    public Order order(long dealId, long userId) {
        Instant now = Instant.now(clock);
        PurchaseResult result = stockStrategy.tryPurchase(dealId, userId, now);
        if (result != PurchaseResult.SUCCESS) {
            throw new TimedealException(ErrorCode.valueOf(result.name()));
        }
        return orderRepository.save(Order.confirmed(dealId, userId, now));
    }
}
