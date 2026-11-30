package com.timedeal.api.stock;

import com.timedeal.api.order.PurchaseResult;

import java.time.Instant;

/**
 * 재고 차감 방식. timedeal.stock-strategy 설정값으로 구현체를 고른다.
 * 성공이면 재고 차감과 구매자 기록까지 끝난 상태다. 주문 저장은 호출하는 쪽이 한다.
 */
public interface StockStrategy {

    PurchaseResult tryPurchase(long dealId, long userId, Instant now);
}
