package com.rag.system.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.StringRedisSerializer;

/**
 * Redis configuration.
 *
 * Phase 1: not used (in-memory chat memory).
 * Phase 4: SemanticCacheService uses redisTemplate for query caching.
 *          Chat memory migrates from in-memory to Redis-backed MessageWindowChatMemory.
 *
 * Connection properties (host, port, password) are bound automatically from
 * spring.data.redis.* in application.yml via Spring Boot auto-configuration.
 */
@Configuration
public class RedisConfig {

    /**
     * General-purpose RedisTemplate with String keys and JSON-serialized values.
     * Used by SemanticCacheService and (Phase 4) chat memory store.
     */
    @Bean
    public RedisTemplate<String, Object> redisTemplate(RedisConnectionFactory connectionFactory) {
        RedisTemplate<String, Object> template = new RedisTemplate<>();
        template.setConnectionFactory(connectionFactory);
        template.setKeySerializer(new StringRedisSerializer());
        template.setHashKeySerializer(new StringRedisSerializer());
        template.setValueSerializer(new GenericJackson2JsonRedisSerializer());
        template.setHashValueSerializer(new GenericJackson2JsonRedisSerializer());
        template.afterPropertiesSet();
        return template;
    }
}
