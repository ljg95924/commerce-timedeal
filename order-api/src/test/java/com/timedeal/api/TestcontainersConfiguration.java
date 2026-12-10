package com.timedeal.api;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.kafka.KafkaContainer;

@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    @Bean
    @ServiceConnection
    MySQLContainer<?> mysqlContainer() {
        return new MySQLContainer<>("mysql:8.4");
    }

    // Redis 전용 Testcontainers 클래스가 없어서 GenericContainer를 쓴다.
    // name = "redis"로 어떤 접속 정보(spring.data.redis.*)를 덮어쓸지 Spring Boot에 알려준다.
    @Bean
    @ServiceConnection(name = "redis")
    GenericContainer<?> redisContainer() {
        return new GenericContainer<>("redis:7.4").withExposedPorts(6379);
    }

    // 로컬 docker-compose와 같은 이미지. spring.kafka.bootstrap-servers를 컨테이너 주소로 바꿔 준다.
    // Kafka 3.9는 컨트롤러 주소로 0.0.0.0을 거부하는데, Testcontainers 1.21.4 기본값이 0.0.0.0이라 시작에 실패한다.
    // 브로커 1대라 컨트롤러는 컨테이너 안에서만 통신하므로 localhost로 바꾼다.
    @Bean
    @ServiceConnection
    KafkaContainer kafkaContainer() {
        return new KafkaContainer("apache/kafka:3.9.0")
                .withEnv("KAFKA_LISTENERS", "PLAINTEXT://0.0.0.0:9092,BROKER://0.0.0.0:9093,CONTROLLER://localhost:9094");
    }
}
