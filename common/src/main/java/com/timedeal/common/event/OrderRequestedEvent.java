package com.timedeal.common.event;

import java.time.Instant;

/**
 * order-api가 Redis 판정에 성공한 주문을 order-consumer에 넘기는 이벤트. 두 모듈이 같은 클래스를 쓰도록 common에 둔다.
 * orderId는 order-api가 만들며, 컨슈머는 이 값으로 중복 처리를 막는다(같은 이벤트가 두 번 와도 주문은 1건).
 */
public record OrderRequestedEvent(String orderId, long dealId, long userId, Instant requestedAt) {

    public static final String TOPIC = "order-requested";
}
