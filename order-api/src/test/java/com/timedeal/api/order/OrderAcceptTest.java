package com.timedeal.api.order;

import com.jayway.jsonpath.JsonPath;
import com.timedeal.api.TestcontainersConfiguration;
import com.timedeal.api.deal.CreateDealRequest;
import com.timedeal.api.deal.DealService;
import com.timedeal.common.event.OrderRequestedEvent;
import com.timedeal.common.order.OrderRepository;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.kafka.KafkaContainer;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class OrderAcceptTest {

    static final Instant START_AT = Instant.parse("2026-01-01T00:00:00Z");

    @Autowired
    MockMvc mockMvc;

    @Autowired
    DealService dealService;

    @Autowired
    StringRedisTemplate redis;

    @Autowired
    OrderRepository orderRepository;

    @Autowired
    KafkaContainer kafka;

    @Test
    void 주문접수시_202와_PENDING_이벤트발행() throws Exception {
        long dealId = dealService.create(new CreateDealRequest("한정판", 10000, 100, START_AT));

        String body = mockMvc.perform(post("/deals/{dealId}/orders", dealId).header("X-User-Id", "7"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn().getResponse().getContentAsString();
        String orderId = JsonPath.read(body, "$.orderId");

        // Kafka에 이벤트가 실제로 저장됐다. 키는 userId다.
        ConsumerRecord<String, String> record = findEvent(orderId);
        assertThat(record.key()).isEqualTo("7");
        assertThat(JsonPath.<Integer>read(record.value(), "$.dealId")).isEqualTo((int) dealId);
        assertThat(JsonPath.<Integer>read(record.value(), "$.userId")).isEqualTo(7);

        // 접수 표시가 Redis에 TTL과 함께 남는다.
        String pendingKey = PendingOrderStore.key(orderId);
        assertThat(redis.opsForValue().get(pendingKey)).isEqualTo("PENDING");
        assertThat(redis.getExpire(pendingKey)).isPositive();

        // order-api는 더 이상 주문을 DB에 쓰지 않는다(컨슈머가 확정할 때 쓴다).
        assertThat(orderRepository.countByDealId(dealId)).isZero();
    }

    /** 테스트 전용 컨슈머로 토픽을 처음부터 읽어 orderId가 같은 이벤트를 찾는다. 최대 10초 기다린다. */
    private ConsumerRecord<String, String> findEvent(String orderId) {
        Map<String, Object> props = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        try (KafkaConsumer<String, String> consumer =
                     new KafkaConsumer<>(props, new StringDeserializer(), new StringDeserializer())) {
            consumer.subscribe(List.of(OrderRequestedEvent.TOPIC));
            long deadline = System.currentTimeMillis() + 10_000;
            while (System.currentTimeMillis() < deadline) {
                for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(500))) {
                    if (orderId.equals(JsonPath.read(record.value(), "$.orderId"))) {
                        return record;
                    }
                }
            }
        }
        throw new AssertionError("10초 안에 이벤트를 받지 못했습니다. orderId=" + orderId);
    }
}
