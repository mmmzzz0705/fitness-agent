package com.fitness.mall.support;

import com.fitness.mall.config.MallRedisKeys;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 秒杀 Redis 原子操作（Lua 脚本）封装：预扣、回补、预热、滑动窗口限流。
 */
@Component
public class SeckillStockSupport {

    private final StringRedisTemplate redis;
    private final DefaultRedisScript<Long> reserveScript;
    private final DefaultRedisScript<Long> restoreScript;
    private final DefaultRedisScript<Long> preheatScript;
    private final DefaultRedisScript<Long> rateLimitScript;

    public SeckillStockSupport(StringRedisTemplate redis) {
        this.redis = redis;
        this.reserveScript = script("scripts/mall/seckill_reserve.lua");
        this.restoreScript = script("scripts/mall/seckill_restore.lua");
        this.preheatScript = script("scripts/mall/seckill_preheat.lua");
        this.rateLimitScript = script("scripts/mall/rate_limit_sliding.lua");
    }

    private static DefaultRedisScript<Long> script(String path) {
        try {
            String text = new String(new ClassPathResource(path).getInputStream().readAllBytes(),
                    StandardCharsets.UTF_8);
            return new DefaultRedisScript<>(text, Long.class);
        } catch (IOException e) {
            throw new IllegalStateException("load lua script failed: " + path, e);
        }
    }

    /** 返回 0 成功；-1 未预热；1 库存不足；2 超出限购 */
    public long reserve(Long itemId, Long userId, int quantity, int limitPerUser) {
        Long r = redis.execute(reserveScript,
                List.of(MallRedisKeys.seckillStock(itemId), MallRedisKeys.seckillUser(itemId)),
                String.valueOf(userId), String.valueOf(quantity), String.valueOf(limitPerUser));
        return r == null ? -1L : r;
    }

    public boolean restore(Long itemId, Long userId, int quantity) {
        Long r = redis.execute(restoreScript,
                List.of(MallRedisKeys.seckillStock(itemId), MallRedisKeys.seckillUser(itemId)),
                String.valueOf(userId), String.valueOf(quantity));
        return r != null && r == 1L;
    }

    public void preheat(Long itemId, int stock, long ttlSeconds) {
        redis.execute(preheatScript,
                List.of(MallRedisKeys.seckillStock(itemId), MallRedisKeys.seckillUser(itemId)),
                String.valueOf(stock), String.valueOf(ttlSeconds));
    }

    public Long remainingStock(Long itemId) {
        String v = redis.opsForValue().get(MallRedisKeys.seckillStock(itemId));
        if (v == null) {
            return null;
        }
        try {
            return Long.parseLong(v);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 滑动窗口限流：true 放行，false 限流 */
    public boolean allowRateLimit(String scope, String id, long windowMs, int limit) {
        long now = System.currentTimeMillis();
        String member = now + "-" + ThreadLocalRandom.current().nextInt(1_000_000);
        Long r = redis.execute(rateLimitScript, List.of(MallRedisKeys.rateLimit(scope, id)),
                String.valueOf(now), String.valueOf(windowMs), String.valueOf(limit), member);
        return r != null && r == 1L;
    }
}
