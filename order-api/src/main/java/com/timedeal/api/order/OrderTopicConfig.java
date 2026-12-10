package com.timedeal.api.order;

import com.timedeal.common.event.OrderRequestedEvent;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/**
 * 앱이 뜰 때 토픽이 없으면 만든다(이미 있으면 그대로 둔다).
 * 직접 만들지 않으면 첫 발행 때 브로커가 기본값(파티션 1개)으로 자동 생성해, 컨슈머를 늘려도 1개만 일하게 된다.
 */
@Configuration
public class OrderTopicConfig {

    /** 같은 그룹에서 동시에 일할 수 있는 컨슈머 수의 상한이 된다. */
    private static final int PARTITIONS = 3;

    @Bean
    public NewTopic orderRequestedTopic() {
        return TopicBuilder.name(OrderRequestedEvent.TOPIC).partitions(PARTITIONS).replicas(1).build();
    }
}
