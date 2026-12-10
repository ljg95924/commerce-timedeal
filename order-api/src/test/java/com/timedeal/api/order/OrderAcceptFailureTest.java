package com.timedeal.api.order;

import com.timedeal.api.TestcontainersConfiguration;
import com.timedeal.api.deal.CreateDealRequest;
import com.timedeal.api.deal.DealService;
import com.timedeal.api.stock.RedisStockKeys;
import com.timedeal.common.event.OrderRequestedEvent;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.kafka.KafkaException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.willThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class OrderAcceptFailureTest {

    static final Instant START_AT = Instant.parse("2026-01-01T00:00:00Z");

    @Autowired
    MockMvc mockMvc;

    @Autowired
    DealService dealService;

    @Autowired
    StringRedisTemplate redis;

    // 진짜 발행기 대신 가짜를 넣어 Kafka 장애를 흉내 낸다.
    @MockitoBean
    OrderPublisher orderPublisher;

    @Test
    void 발행실패시_503_재고와_구매자와_PENDING_복원() throws Exception {
        long dealId = dealService.create(new CreateDealRequest("한정판", 10000, 100, START_AT));
        willThrow(new KafkaException("브로커 장애 흉내")).given(orderPublisher).publish(any());

        mockMvc.perform(post("/deals/{dealId}/orders", dealId).header("X-User-Id", "1"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("PUBLISH_FAILED"));

        // 발행하려던 이벤트에서 orderId를 꺼내 PENDING 키가 지워졌는지 본다.
        ArgumentCaptor<OrderRequestedEvent> event = ArgumentCaptor.forClass(OrderRequestedEvent.class);
        then(orderPublisher).should().publish(event.capture());
        assertThat(redis.hasKey(PendingOrderStore.key(event.getValue().orderId()))).isFalse();

        // Redis 차감은 성공했었지만 접수가 실패했으므로 재고와 구매자 기록이 되돌아가야 한다. 그래야 다시 주문할 수 있다.
        assertThat(redis.opsForValue().get(RedisStockKeys.stock(dealId))).isEqualTo("100");
        assertThat(redis.opsForSet().isMember(RedisStockKeys.buyers(dealId), "1")).isFalse();
    }
}
