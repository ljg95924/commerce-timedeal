package com.timedeal.api.order;

import com.timedeal.api.stock.StockStrategy;
import com.timedeal.api.support.ErrorCode;
import com.timedeal.api.support.TimedealException;
import com.timedeal.common.event.OrderRequestedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/**
 * 2단계: 주문을 접수만 하고, 확정(결제·DB 저장)은 order-consumer가 Kafka 이벤트를 받아 처리한다.
 * DB에 쓰지 않으므로 트랜잭션도 DB 커넥션도 쓰지 않는다.
 */
@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    private final StockStrategy stockStrategy;
    private final PendingOrderStore pendingOrderStore;
    private final OrderPublisher orderPublisher;
    private final Clock clock;

    public OrderService(StockStrategy stockStrategy, PendingOrderStore pendingOrderStore,
                        OrderPublisher orderPublisher, Clock clock) {
        this.stockStrategy = stockStrategy;
        this.pendingOrderStore = pendingOrderStore;
        this.orderPublisher = orderPublisher;
        this.clock = clock;
    }

    /**
     * Redis 판정 → PENDING 표시 → Kafka 발행 순서로 접수하고 주문 ID를 돌려준다.
     * PENDING 표시를 발행보다 먼저 한다. 발행 뒤에 하면, 컨슈머가 먼저 확정하고 PENDING을 지운 다음에
     * 이쪽이 PENDING을 써서 확정된 주문이 계속 PENDING으로 보일 수 있다.
     * 접수에 실패하면 재고와 PENDING 표시를 되돌린다. 202를 받았는데 확정되지 않는 주문이 생기지 않게 하기 위해서다.
     */
    public String order(long dealId, long userId) {
        Instant now = Instant.now(clock);
        PurchaseResult result = stockStrategy.tryPurchase(dealId, userId, now);
        if (result != PurchaseResult.SUCCESS) {
            throw new TimedealException(ErrorCode.valueOf(result.name()));
        }
        String orderId = UUID.randomUUID().toString();
        try {
            pendingOrderStore.save(orderId);
            orderPublisher.publish(new OrderRequestedEvent(orderId, dealId, userId, now));
        } catch (RuntimeException e) {
            log.warn("주문 접수에 실패해 재고를 되돌립니다. orderId={}, dealId={}, userId={}", orderId, dealId, userId, e);
            stockStrategy.restore(dealId, userId);
            pendingOrderStore.delete(orderId);
            throw new TimedealException(ErrorCode.PUBLISH_FAILED);
        }
        return orderId;
    }
}
