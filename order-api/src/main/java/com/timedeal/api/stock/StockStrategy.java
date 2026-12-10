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

    /** 딜을 만든 직후 호출된다. 재고 원본(Redis)에 재고와 시작 시각을 준비한다. */
    void initialize(Deal deal);

    /** 남은 재고를 원본(Redis)에서 읽는다. DB의 Deal.remainingQuantity는 처음 값 그대로라 쓰면 안 된다. */
    int remainingQuantity(Deal deal);

    /**
     * tryPurchase가 남긴 재고·구매자 기록을 되돌린다(재고 +1, 구매자에서 제거).
     * 같은 사용자에 대해 여러 번 호출돼도 재고는 한 번만 늘어나야 한다.
     */
    void restore(long dealId, long userId);
}
