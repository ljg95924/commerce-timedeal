package com.timedeal.api.stock;

import com.timedeal.api.deal.Deal;
import com.timedeal.api.order.PurchaseResult;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * 1단계: 재고와 구매자 목록의 원본을 Redis에 두고, 확인과 차감을 Lua 스크립트 하나로 원자적으로 처리한다.
 * DB 락을 쓰지 않으며, 품절 요청은 DB에 닿기 전에 Redis에서 거절된다.
 */
@Component
@ConditionalOnProperty(name = "timedeal.stock-strategy", havingValue = "redis-lua")
public class RedisLuaStockStrategy implements StockStrategy {

    private static final RedisScript<String> PURCHASE =
            RedisScript.of(new ClassPathResource("scripts/purchase.lua"), String.class);
    private static final RedisScript<Long> RESTORE =
            RedisScript.of(new ClassPathResource("scripts/restore.lua"), Long.class);

    private final StringRedisTemplate redis;

    public RedisLuaStockStrategy(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public PurchaseResult tryPurchase(long dealId, long userId, Instant now) {
        String result = redis.execute(PURCHASE,
                List.of(RedisStockKeys.stock(dealId), RedisStockKeys.buyers(dealId), RedisStockKeys.startAt(dealId)),
                String.valueOf(userId), String.valueOf(now.toEpochMilli()));
        return PurchaseResult.valueOf(result);
    }

    /**
     * 재고와 시작 시각을 MSET 한 번으로 함께 저장한다. 따로 저장하면 그 사이에 들어온 주문이
     * 재고 키는 있는데 시작 시각 키가 없는 상태를 보고 스크립트가 실패할 수 있다.
     */
    @Override
    public void initialize(Deal deal) {
        long dealId = deal.getId();
        redis.opsForValue().multiSet(Map.of(
                RedisStockKeys.stock(dealId), String.valueOf(deal.getTotalQuantity()),
                RedisStockKeys.startAt(dealId), String.valueOf(deal.getStartAt().toEpochMilli())));
    }

    @Override
    public int remainingQuantity(Deal deal) {
        return Integer.parseInt(redis.opsForValue().get(RedisStockKeys.stock(deal.getId())));
    }

    @Override
    public void restore(long dealId, long userId) {
        redis.execute(RESTORE,
                List.of(RedisStockKeys.stock(dealId), RedisStockKeys.buyers(dealId)),
                String.valueOf(userId));
    }
}
