package com.timedeal.api.order;

import com.timedeal.common.event.OrderRequestedEvent;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Component;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 주문 이벤트를 Kafka에 보낸다. 실패하면 RuntimeException을 던지고, 처리(재고 복원)는 호출하는 쪽이 한다.
 * 메시지 키는 userId다. 같은 사용자의 이벤트는 같은 파티션에 들어가 순서가 지켜진다.
 * dealId를 키로 쓰면 인기 딜 하나의 주문이 전부 파티션 하나에 몰려, 컨슈머를 늘려도 1개만 일한다.
 */
@Component
public class OrderPublisher {

    private static final long ACK_TIMEOUT_SECONDS = 3;

    private final KafkaTemplate<String, OrderRequestedEvent> kafkaTemplate;
    private final boolean awaitAck;

    public OrderPublisher(KafkaTemplate<String, OrderRequestedEvent> kafkaTemplate,
                          @Value("${timedeal.kafka.await-ack}") boolean awaitAck) {
        this.kafkaTemplate = kafkaTemplate;
        this.awaitAck = awaitAck;
    }

    public void publish(OrderRequestedEvent event) {
        // 키는 여기서만 만든다. 다른 곳에서 형식을 다르게 만들면(예: 공백, 0 채움) 같은 사용자가 다른 파티션으로 흩어진다.
        String key = String.valueOf(event.userId());
        CompletableFuture<SendResult<String, OrderRequestedEvent>> future =
                kafkaTemplate.send(OrderRequestedEvent.TOPIC, key, event);
        if (!awaitAck) {
            return;
        }
        try {
            future.get(ACK_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new KafkaException("발행 확인을 기다리다 인터럽트됐습니다.", e);
        } catch (ExecutionException | TimeoutException e) {
            throw new KafkaException("주문 이벤트 발행에 실패했습니다. orderId=" + event.orderId(), e);
        }
    }
}
