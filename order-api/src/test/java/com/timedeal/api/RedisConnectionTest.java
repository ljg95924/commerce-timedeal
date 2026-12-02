package com.timedeal.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/** 테스트용 Redis 컨테이너에 실제로 연결되는지 확인한다. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class RedisConnectionTest {

    @Autowired
    StringRedisTemplate redis;

    @Test
    void 테스트_Redis에_쓰고_읽을_수_있다() {
        redis.opsForValue().set("connection-test", "ok");

        assertThat(redis.opsForValue().get("connection-test")).isEqualTo("ok");
    }
}
