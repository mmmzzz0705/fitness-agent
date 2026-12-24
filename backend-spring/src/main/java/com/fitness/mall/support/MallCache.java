package com.fitness.mall.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Arrays;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 商品/详情缓存封装（Cache Aside + 随机 TTL 抖动 + 空值缓存防穿透）。
 */
@Component
public class MallCache {

    public static final String NULL_MARK = "NULL";

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public MallCache(StringRedisTemplate redis, ObjectMapper objectMapper) {
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    public String getRaw(String key) {
        return redis.opsForValue().get(key);
    }

    public <T> T parse(String raw, Class<T> type) {
        try {
            return objectMapper.readValue(raw, type);
        } catch (Exception e) {
            return null;
        }
    }

    public void put(String key, Object value, Duration baseTtl) {
        try {
            long jitter = ThreadLocalRandom.current().nextLong(121);
            redis.opsForValue().set(key, objectMapper.writeValueAsString(value), baseTtl.plusSeconds(jitter));
        } catch (Exception ignored) {
            // 缓存写失败不影响主流程
        }
    }

    public void putNull(String key, Duration ttl) {
        redis.opsForValue().set(key, NULL_MARK, ttl);
    }

    public void evict(String... keys) {
        if (keys == null || keys.length == 0) {
            return;
        }
        redis.delete(Arrays.asList(keys));
    }
}
