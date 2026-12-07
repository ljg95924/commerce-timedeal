package com.timedeal.api.stock;

import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.data.redis.RedisConnectionDetails;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * redis-lock 전략에서만 Redisson 클라이언트를 만든다.
 * 접속 정보는 Spring의 RedisConnectionDetails에서 가져온다. 운영에서는 application.yml 값,
 * 테스트에서는 Testcontainers(@ServiceConnection)가 띄운 컨테이너 주소가 들어온다.
 */
@Configuration
@ConditionalOnProperty(name = "timedeal.stock-strategy", havingValue = "redis-lock")
public class RedissonConfig {

    @Bean(destroyMethod = "shutdown")
    public RedissonClient redissonClient(RedisConnectionDetails connectionDetails) {
        RedisConnectionDetails.Standalone server = connectionDetails.getStandalone();
        Config config = new Config();
        config.useSingleServer().setAddress("redis://" + server.getHost() + ":" + server.getPort());
        return Redisson.create(config);
    }
}
