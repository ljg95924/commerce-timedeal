package com.timedeal.api.stock;

import com.timedeal.api.TestcontainersConfiguration;
import com.timedeal.api.deal.CreateDealRequest;
import com.timedeal.api.deal.DealService;
import com.timedeal.api.order.OrderService;
import com.timedeal.api.order.PurchaseResult;
import com.timedeal.api.support.ErrorCode;
import com.timedeal.api.support.TimedealException;
import com.timedeal.common.order.OrderRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.Instant;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

// 테스트 클래스에 @Transactional을 붙이지 않는다. 작업 스레드는 테스트 트랜잭션을 공유하지 않는다.
@SpringBootTest(properties = "timedeal.stock-strategy=redis-lua")
@Import(TestcontainersConfiguration.class)
class RedisLuaStockStrategyTest {

    static final Instant START_AT = Instant.parse("2026-01-01T00:00:00Z");

    @Autowired
    OrderService orderService;

    @Autowired
    DealService dealService;

    @Autowired
    StockStrategy stockStrategy;

    // 평소에는 진짜 OrderRepository처럼 동작하고, 필요한 테스트에서만 save가 실패하도록 바꿀 수 있다.
    // 테스트가 끝나면 Spring이 원래 동작으로 되돌린다.
    @MockitoSpyBean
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

        assertThat(unexpected).isEmpty();
        assertThat(success.get()).isEqualTo(100);
        assertThat(soldOut.get()).isEqualTo(100);
        assertThat(orderRepository.countByDealId(dealId)).isEqualTo(100);
        // Redis 전략에서는 재고의 원본이 Redis다. DB의 remainingQuantity는 처음 값 그대로라 확인하지 않는다.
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

    @Test
    void 없는딜은_DEAL_NOT_FOUND() {
        // 만든 적 없는 딜이라 Redis에 재고 키가 없다.
        assertThat(stockStrategy.tryPurchase(999_999L, 1, START_AT)).isEqualTo(PurchaseResult.DEAL_NOT_FOUND);
    }

    @Test
    void 시작전_NOT_STARTED_정각은_허용() {
        long dealId = createDeal(100);

        // tryPurchase는 now를 인자로 받으므로 Clock을 가짜로 바꿀 필요가 없다.
        assertThat(stockStrategy.tryPurchase(dealId, 1, START_AT.minusMillis(1))).isEqualTo(PurchaseResult.NOT_STARTED);
        assertThat(stockStrategy.tryPurchase(dealId, 1, START_AT)).isEqualTo(PurchaseResult.SUCCESS);
    }

    @Test
    void restore_두번_호출해도_재고는_1만_증가() {
        long dealId = createDeal(100);
        long userId = 1;
        assertThat(stockStrategy.tryPurchase(dealId, userId, START_AT)).isEqualTo(PurchaseResult.SUCCESS);
        assertThat(redis.opsForValue().get(RedisStockKeys.stock(dealId))).isEqualTo("99");

        // 결제 실패 메시지가 중복 처리되는 상황 (2단계 Kafka 재전달)
        stockStrategy.restore(dealId, userId);
        stockStrategy.restore(dealId, userId);

        assertThat(redis.opsForValue().get(RedisStockKeys.stock(dealId))).isEqualTo("100");
        assertThat(redis.opsForSet().isMember(RedisStockKeys.buyers(dealId), String.valueOf(userId))).isFalse();
    }

    @Test
    void DB저장_실패시_Redis_재고와_구매자_복원() {
        long dealId = createDeal(100);
        long userId = 1;
        doThrow(new DataAccessResourceFailureException("DB 장애 흉내")).when(orderRepository).save(any());

        assertThatThrownBy(() -> orderService.order(dealId, userId))
                .isInstanceOf(DataAccessResourceFailureException.class);

        // Redis에서는 차감이 성공했지만 주문이 저장되지 않았으므로, 재고와 구매자 기록이 되돌아가야 한다.
        assertThat(redis.opsForValue().get(RedisStockKeys.stock(dealId))).isEqualTo("100");
        assertThat(redis.opsForSet().isMember(RedisStockKeys.buyers(dealId), String.valueOf(userId))).isFalse();
    }

    @Test
    void 조회와_통계의_남은재고는_Redis_값() {
        long dealId = createDeal(100);
        orderService.order(dealId, 1);

        // DB의 remainingQuantity는 100 그대로지만, 원본인 Redis 값(99)이 보여야 한다.
        assertThat(dealService.get(dealId).remainingQuantity()).isEqualTo(99);
        assertThat(dealService.stats(dealId).remainingQuantity()).isEqualTo(99);
    }

    /** DealService로 만들어야 DB 저장과 Redis 키 초기화가 함께 일어난다. */
    private long createDeal(int quantity) {
        return dealService.create(new CreateDealRequest("한정판", 10000, quantity, START_AT));
    }
}
