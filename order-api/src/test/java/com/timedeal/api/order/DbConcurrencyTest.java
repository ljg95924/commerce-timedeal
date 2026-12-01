package com.timedeal.api.order;

import com.timedeal.api.TestcontainersConfiguration;
import com.timedeal.api.deal.Deal;
import com.timedeal.api.deal.DealRepository;
import com.timedeal.api.support.ErrorCode;
import com.timedeal.api.support.TimedealException;
import com.timedeal.common.order.OrderRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import java.time.Instant;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

// ① 전략을 설정으로 고정한다. 락 없는 버전과 비교하려면 "db"로 바꿔서 돌려본다.
// 테스트 클래스에 @Transactional을 붙이지 않는다. 작업 스레드는 테스트 트랜잭션을 공유하지 않는다.
@SpringBootTest(properties = "timedeal.stock-strategy=db-pessimistic")
@Import(TestcontainersConfiguration.class)
class DbConcurrencyTest {

    @Autowired
    OrderService orderService;

    @Autowired
    DealRepository dealRepository;

    @Autowired
    OrderRepository orderRepository;

    @Test
    void 비관적락_동시요청시_초과판매_없음() throws Exception {
        long dealId = dealRepository.save(
                new Deal("한정판", 10000, 100, Instant.parse("2026-01-01T00:00:00Z"))).getId();

        int requestCount = 200;
        ExecutorService executor = Executors.newFixedThreadPool(32);
        CountDownLatch ready = new CountDownLatch(1);           // ② 출발 신호: 모든 스레드를 출발선에 세운다
        CountDownLatch done = new CountDownLatch(requestCount); // ③ 전부 끝났는지

        // 여러 스레드가 동시에 값을 바꾸므로 스레드 안전한 타입을 쓴다 (int++나 ArrayList는 값이 유실된다)
        AtomicInteger success = new AtomicInteger();               // 주문 성공 수
        AtomicInteger soldOut = new AtomicInteger();               // 품절 응답 수 (예상된 실패)
        Queue<Throwable> unexpected = new ConcurrentLinkedQueue<>(); // 예상 못 한 예외 (비어 있어야 정상)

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

        ready.countDown();                // 동시에 출발
        assertThat(done.await(30, TimeUnit.SECONDS)).isTrue();
        executor.shutdown();

        // 예상 못 한 예외부터 확인한다. 실패하면 어떤 예외였는지 메시지에 그대로 나온다.
        assertThat(unexpected).isEmpty();
        assertThat(success.get()).isEqualTo(100);
        assertThat(soldOut.get()).isEqualTo(100);
        assertThat(orderRepository.countByDealId(dealId)).isEqualTo(100);
        assertThat(dealRepository.findById(dealId).orElseThrow().getRemainingQuantity()).isZero();
    }

    @Test
    void 같은사용자_동시_10회요청시_1건만_성공() throws Exception {
        long dealId = dealRepository.save(
                new Deal("한정판", 10000, 100, Instant.parse("2026-01-01T00:00:00Z"))).getId();

        int requestCount = 10;
        long userId = 1;
        ExecutorService executor = Executors.newFixedThreadPool(requestCount);
        CountDownLatch ready = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(requestCount);

        AtomicInteger success = new AtomicInteger();
        AtomicInteger alreadyPurchased = new AtomicInteger();      // 중복 구매 응답 수 (예상된 실패)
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
        assertThat(dealRepository.findById(dealId).orElseThrow().getRemainingQuantity()).isEqualTo(99);
    }
}
