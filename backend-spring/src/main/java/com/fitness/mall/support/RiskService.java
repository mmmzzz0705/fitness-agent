package com.fitness.mall.support;

import com.fitness.common.BusinessException;
import com.fitness.mall.config.MallRedisKeys;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 风控黑名单：Redis Set 维护用户 / IP 黑名单，秒杀下单前校验。
 */
@Service
public class RiskService {

    private final StringRedisTemplate redis;

    public RiskService(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public void assertNotBlocked(Long userId, String ip) {
        if (Boolean.TRUE.equals(redis.opsForSet().isMember(MallRedisKeys.BLACKLIST_USER, String.valueOf(userId)))) {
            throw new BusinessException(403, "当前账号已被风控限制，无法参与秒杀");
        }
        if (ip != null && !ip.isBlank()
                && Boolean.TRUE.equals(redis.opsForSet().isMember(MallRedisKeys.BLACKLIST_IP, ip))) {
            throw new BusinessException(403, "当前网络已被风控限制，无法参与秒杀");
        }
    }

    public void add(String type, String value) {
        redis.opsForSet().add(key(type), value.trim());
    }

    public void remove(String type, String value) {
        redis.opsForSet().remove(key(type), value.trim());
    }

    public List<String> list(String type) {
        return new ArrayList<>(redis.opsForSet().members(key(type)));
    }

    private String key(String type) {
        if ("USER".equalsIgnoreCase(type)) {
            return MallRedisKeys.BLACKLIST_USER;
        }
        if ("IP".equalsIgnoreCase(type)) {
            return MallRedisKeys.BLACKLIST_IP;
        }
        throw new BusinessException(400, "黑名单类型仅支持 USER / IP");
    }
}
