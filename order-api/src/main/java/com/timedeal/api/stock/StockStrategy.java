package com.timedeal.api.stock;

import com.timedeal.api.deal.Deal;
import com.timedeal.api.order.PurchaseResult;

import java.time.Instant;

/**
 * 재고 차감 방식. timedeal.stock-strategy 설정값으로 구현체를 고른다.
 * 성공이면 재고 차감과 구매자 기록까지 끝난 상태다. 주문 저장은 호출하는 쪽이 한다.
 */
public interface StockStrategy {

    PurchaseResult tryPurchase(long dealId, long userId, Instant now);

    /** 딜을 만든 직후 호출된다. 재고 원본이 DB 밖에 있는 방식은 여기서 재고를 준비한다. */
    void initialize(Deal deal);

    /** 남은 재고를 원본에서 읽는다. Redis 전략에서 DB의 Deal.remainingQuantity는 처음 값 그대로라 쓰면 안 된다. */
    int remainingQuantity(Deal deal);

    /**
     * tryPurchase가 DB 트랜잭션 밖(Redis)에 남긴 재고·구매자 기록을 되돌린다(재고 +1, 구매자에서 제거).
     * 같은 사용자에 대해 여러 번 호출돼도 재고는 한 번만 늘어나야 한다.
     * DB 안에서 차감하는 전략은 주문 트랜잭션 롤백으로 이미 되돌아가므로 아무것도 하지 않는다.
     * 따라서 DB 전략에서는 커밋이 끝난 주문을 취소하는 용도로 쓸 수 없다(재고가 복원되지 않는다).
     */
    void restore(long dealId, long userId);
}
