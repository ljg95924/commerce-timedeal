package com.timedeal.api.stock;

import com.timedeal.api.deal.Deal;
import com.timedeal.api.order.PurchaseResult;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 1단계 비교용: Redisson 분산락으로 딜 하나의 주문을 한 줄로 세우고, 락 안에서 Redis 명령을 하나씩 보낸다.
 * 키와 판정 순서는 redis-lua와 같다. 차이는 원자성을 얻는 방법뿐이다(스크립트 한 번 vs 락 + 왕복 여러 번).
 *
 * leaseTime을 1초로 고정해서 Redisson watchdog(자동 연장)이 꺼진다. GC 멈춤이나 네트워크 지연으로
 * 락 안의 작업이 1초를 넘기면 락이 먼저 풀려 다른 요청이 들어오고, 확인 후 실행 경쟁이 다시 생긴다.
 */
@Component
@ConditionalOnProperty(name = "timedeal.stock-strategy", havingValue = "redis-lock")
public class RedisLockStockStrategy implements StockStrategy {

    private static final Logger log = LoggerFactory.getLogger(RedisLockStockStrategy.class);

    private static final long WAIT_SECONDS = 3;
    private static final long LEASE_SECONDS = 1;
    private static final RedisScript<Long> RESTORE =
            RedisScript.of(new ClassPathResource("scripts/restore.lua"), Long.class);

    private final RedissonClient redisson;
    private final StringRedisTemplate redis;

    public RedisLockStockStrategy(RedissonClient redisson, StringRedisTemplate redis) {
        this.redisson = redisson;
        this.redis = redis;
    }

    @Override
    public PurchaseResult tryPurchase(long dealId, long userId, Instant now) {
        RLock lock = redisson.getLock(RedisStockKeys.lock(dealId));
        if (!acquire(lock)) {
            return PurchaseResult.LOCK_TIMEOUT;
        }
        try {
            String stock = redis.opsForValue().get(RedisStockKeys.stock(dealId));
            if (stock == null) {
                return PurchaseResult.DEAL_NOT_FOUND;
            }
            long startAt = Long.parseLong(redis.opsForValue().get(RedisStockKeys.startAt(dealId)));
            if (now.toEpochMilli() < startAt) {
                return PurchaseResult.NOT_STARTED;
            }
            String member = String.valueOf(userId);
            if (Boolean.TRUE.equals(redis.opsForSet().isMember(RedisStockKeys.buyers(dealId), member))) {
                return PurchaseResult.ALREADY_PURCHASED;
            }
            if (Integer.parseInt(stock) <= 0) {
                return PurchaseResult.SOLD_OUT;
            }
            redis.opsForValue().decrement(RedisStockKeys.stock(dealId));
            redis.opsForSet().add(RedisStockKeys.buyers(dealId), member);
            return PurchaseResult.SUCCESS;
        } finally {
            release(lock);
        }
    }

    /** redis-lua와 같다. 재고 원본이 Redis라 키를 준비한다. */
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

    /**
     * 복원은 락 없이 restore.lua로 한다. 재고를 늘리기만 하므로 락 안의 "확인 후 차감"과 겹쳐도 초과 판매가 생기지 않는다.
     * 락을 쓰면 몰리는 시간에 락 대기 실패로 복원이 빠져 재고가 영영 줄어든 채로 남을 수 있다.
     */
    @Override
    public void restore(long dealId, long userId) {
        redis.execute(RESTORE,
                List.of(RedisStockKeys.stock(dealId), RedisStockKeys.buyers(dealId)),
                String.valueOf(userId));
    }

    private boolean acquire(RLock lock) {
        try {
            return lock.tryLock(WAIT_SECONDS, LEASE_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /**
     * 락이 이미 만료됐으면(leaseTime 초과, Redis 시계 점프 등) unlock()이 IllegalMonitorStateException을 던진다.
     * isHeldByCurrentThread()로 먼저 확인하지 않는다. 확인과 해제 사이에 만료될 수 있기 때문이다(확인 후 실행 경쟁).
     * 예외를 밖으로 던지지 않는다. 구매 결과는 이미 Redis에 반영됐으므로, 던지면 성공한 구매의 주문이 저장되지 않는다.
     */
    private void release(RLock lock) {
        try {
            lock.unlock();
        } catch (IllegalMonitorStateException e) {
            log.warn("락이 해제 전에 만료됐습니다. 상호 배제가 깨졌을 수 있습니다: {}", lock.getName());
        }
    }
}
