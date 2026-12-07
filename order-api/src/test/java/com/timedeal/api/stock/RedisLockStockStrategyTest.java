package com.timedeal.api.stock;

import com.timedeal.api.TestcontainersConfiguration;
import com.timedeal.api.deal.CreateDealRequest;
import com.timedeal.api.deal.DealService;
import com.timedeal.api.order.OrderService;
import com.timedeal.api.support.ErrorCode;
import com.timedeal.api.support.TimedealException;
import com.timedeal.common.order.OrderRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Instant;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

// RedisLuaStockStrategyTest의 동시성 테스트 두 개를 분산락 방식으로 돌린다. 결과(정확성)는 같아야 한다.
@SpringBootTest(properties = "timedeal.stock-strategy=redis-lock")
@Import(TestcontainersConfiguration.class)
class RedisLockStockStrategyTest {

    static final Instant START_AT = Instant.parse("2026-01-01T00:00:00Z");

    @Autowired
    OrderService orderService;

    @Autowired
    DealService dealService;

    @Autowired
    OrderRepository orderRepository;

    @Autowired
    StringRedisTemplate redis;

    @Test
    void 동시_200명_재고100_정확히100건() throws Exception {
        long dealId = createDeal(100);

        int requestCount = 200;
        ExecutorService executor = Executors.newFixedThreadPool(32);
        CountDownLatch ready = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(requestCount);

        AtomicInteger success = new AtomicInteger();
        AtomicInteger soldOut = new AtomicInteger();
        Queue<Throwable> unexpected = new ConcurrentLinkedQueue<>();

        for (int i = 0; i < requestCount; i++) {
            long userId = i + 1;
            executor.submit(() -> {
                try {
                    ready.await();
                    orderService.order(dealId, userId);
                    success.incrementAndGet();
                } catch (TimedealException e) {
                    if (e.getErrorCode() == ErrorCode.SOLD_OUT) {
                        soldOut.incrementAndGet();
                    } else {
                        unexpected.add(e);
                    }
                } catch (Exception e) {
                    unexpected.add(e);
                } finally {
                    done.countDown();
                }
            });
        }

        ready.countDown();
        assertThat(done.await(30, TimeUnit.SECONDS)).isTrue();
        executor.shutdown();

        // LOCK_TIMEOUT도 unexpected로 잡힌다. 200건 × 수 ms라 대기 3초 안에 모두 락을 얻어야 한다.
        assertThat(unexpected).isEmpty();
        assertThat(success.get()).isEqualTo(100);
        assertThat(soldOut.get()).isEqualTo(100);
        assertThat(orderRepository.countByDealId(dealId)).isEqualTo(100);
        assertThat(redis.opsForValue().get(RedisStockKeys.stock(dealId))).isEqualTo("0");
        assertThat(redis.opsForSet().size(RedisStockKeys.buyers(dealId))).isEqualTo(100);
    }

    @Test
    void 같은사용자_동시_10회요청_1건만_성공() throws Exception {
        long dealId = createDeal(100);

        int requestCount = 10;
        long userId = 1;
        ExecutorService executor = Executors.newFixedThreadPool(requestCount);
        CountDownLatch ready = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(requestCount);

        AtomicInteger success = new AtomicInteger();
        AtomicInteger alreadyPurchased = new AtomicInteger();
        Queue<Throwable> unexpected = new ConcurrentLinkedQueue<>();

        for (int i = 0; i < requestCount; i++) {
            executor.submit(() -> {
                try {
                    ready.await();
                    orderService.order(dealId, userId);
                    success.incrementAndGet();
                } catch (TimedealException e) {
                    if (e.getErrorCode() == ErrorCode.ALREADY_PURCHASED) {
                        alreadyPurchased.incrementAndGet();
                    } else {
                        unexpected.add(e);
                    }
                } catch (Exception e) {
                    unexpected.add(e);
                } finally {
                    done.countDown();
                }
            });
        }

        ready.countDown();
        assertThat(done.await(30, TimeUnit.SECONDS)).isTrue();
        executor.shutdown();

        assertThat(unexpected).isEmpty();
        assertThat(success.get()).isEqualTo(1);
        assertThat(alreadyPurchased.get()).isEqualTo(9);
        assertThat(orderRepository.countByDealId(dealId)).isEqualTo(1);
        assertThat(redis.opsForValue().get(RedisStockKeys.stock(dealId))).isEqualTo("99");
    }

    private long createDeal(int quantity) {
        return dealService.create(new CreateDealRequest("한정판", 10000, quantity, START_AT));
    }
}
