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
 * 0단계 비교용: 딜 행에 비관적 락(SELECT ... FOR UPDATE)을 걸고 확인·차감한다.
 * 락은 호출한 쪽 트랜잭션(OrderService.order)이 커밋될 때까지 유지되므로, 같은 딜에 대한 주문은 한 줄로 처리된다.
 * 락 조회는 반드시 트랜잭션의 첫 조회여야 한다(호출한 쪽에서 먼저 조회해도 안 된다).
 * 1. 앞에 일반 조회가 있으면(테이블 무관) MySQL REPEATABLE READ 스냅샷이 그 시점에 고정되어,
 *    락을 얻은 뒤의 중복 구매 확인이 다른 트랜잭션이 커밋한 주문을 보지 못한다.
 * 2. 같은 딜을 미리 읽어 두면 영속성 컨텍스트의 기존 엔티티가 그대로 반환되어, 락 조회로 읽은 최신 재고가 반영되지 않는다.
 */
@Component
@ConditionalOnProperty(name = "timedeal.stock-strategy", havingValue = "db-pessimistic")
public class PessimisticDbStockStrategy implements StockStrategy {

    private final DealRepository dealRepository;
    private final OrderRepository orderRepository;

    public PessimisticDbStockStrategy(DealRepository dealRepository, OrderRepository orderRepository) {
        this.dealRepository = dealRepository;
        this.orderRepository = orderRepository;
    }

    @Override
    public PurchaseResult tryPurchase(long dealId, long userId, Instant now) {
        Optional<Deal> found = dealRepository.findForUpdate(dealId);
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
