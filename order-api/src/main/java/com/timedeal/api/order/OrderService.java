package com.timedeal.api.order;

import com.timedeal.api.stock.StockStrategy;
import com.timedeal.api.support.ErrorCode;
import com.timedeal.api.support.TimedealException;
import com.timedeal.common.order.Order;
import com.timedeal.common.order.OrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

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
        restoreStockOnRollback(dealId, userId);
        return orderRepository.save(Order.confirmed(dealId, userId, now));
    }

    /**
     * 이 트랜잭션이 롤백되면 재고를 되돌리도록 예약한다. 구매에 성공한 뒤에만 등록하므로 품절·중복 구매로 인한 롤백에는 반응하지 않는다.
     * INSERT는 커밋 때 실행되어 save() 호출 시점이 아니라 커밋 시점에 실패할 수 있다. 그래서 try/catch가 아니라
     * 트랜잭션 완료 결과에 반응한다. 커밋 결과를 알 수 없는 경우(STATUS_UNKNOWN)는 되돌리지 않는다.
     * 실제로 저장됐다면 초과 판매가 되기 때문이다(덜 팔리는 쪽을 택한다).
     */
    private void restoreStockOnRollback(long dealId, long userId) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) {
                    stockStrategy.restore(dealId, userId);
                }
            }
        });
    }
}
