package com.timedeal.api.stock;

import com.timedeal.api.deal.Deal;
import com.timedeal.api.deal.DealRepository;
import com.timedeal.api.order.PurchaseResult;
import com.timedeal.common.order.OrderRepository;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;

/**
 * 0단계 기준선: DB만으로 조회 후 확인하고 차감한다. 락이 없어서 동시 요청에서 경쟁 상태가 생긴다(의도된 동작).
 * 호출하는 쪽의 트랜잭션 안에서 실행되어야 변경 감지로 재고가 저장된다.
 */
@Component
@ConditionalOnProperty(name = "timedeal.stock-strategy", havingValue = "db")
public class DbStockStrategy implements StockStrategy {

    private final DealRepository dealRepository;
    private final OrderRepository orderRepository;

    public DbStockStrategy(DealRepository dealRepository, OrderRepository orderRepository) {
        this.dealRepository = dealRepository;
        this.orderRepository = orderRepository;
    }

    @Override
    public PurchaseResult tryPurchase(long dealId, long userId, Instant now) {
        Optional<Deal> found = dealRepository.findById(dealId);
        if (found.isEmpty()) {
            return PurchaseResult.DEAL_NOT_FOUND;
        }
        Deal deal = found.get();
        if (!deal.isStarted(now)) {
            return PurchaseResult.NOT_STARTED;
        }
        if (orderRepository.existsByDealIdAndUserId(dealId, userId)) {
            return PurchaseResult.ALREADY_PURCHASED;
        }
        if (deal.isSoldOut()) {
            return PurchaseResult.SOLD_OUT;
        }
        deal.decreaseQuantity();
        return PurchaseResult.SUCCESS;
    }

    /** 재고 원본이 DB의 Deal.remainingQuantity라 따로 준비할 것이 없다. */
    @Override
    public void initialize(Deal deal) {
    }

    @Override
    public int remainingQuantity(Deal deal) {
        return deal.getRemainingQuantity();
    }

    /** 차감이 주문 저장과 같은 DB 트랜잭션에서 일어나므로, 저장이 실패하면 롤백으로 함께 되돌아간다. */
    @Override
    public void restore(long dealId, long userId) {
    }
}
