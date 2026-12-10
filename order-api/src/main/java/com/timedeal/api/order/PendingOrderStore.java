package com.timedeal.api.order;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * 접수됐지만 아직 컨슈머가 확정하지 않은 주문을 Redis에 표시한다(order:{orderId} = PENDING).
 * 주문 상태 조회에서 "DB에는 없지만 접수는 된 주문"을 구분하는 데 쓴다. 컨슈머가 확정하면 지운다.
 * TTL은 컨슈머가 끝내 처리하지 못한 경우 키가 영원히 남지 않게 하는 안전장치다.
 */
@Component
public class PendingOrderStore {

    private static final Duration TTL = Duration.ofHours(1);
    private static final String PENDING = "PENDING";

    private final StringRedisTemplate redis;

    public PendingOrderStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public void save(String orderId) {
        redis.opsForValue().set(key(orderId), PENDING, TTL);
    }

    public void delete(String orderId) {
        redis.delete(key(orderId));
    }

    static String key(String orderId) {
        return "order:" + orderId;
    }
}
