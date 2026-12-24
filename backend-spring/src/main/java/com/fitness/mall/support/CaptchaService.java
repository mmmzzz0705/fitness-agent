package com.fitness.mall.support;

import com.fitness.common.BusinessException;
import com.fitness.mall.config.MallRedisKeys;
import com.fitness.mall.dto.CaptchaVO;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 算术验证码（一次性、120 秒有效），用于秒杀防刷；压测可通过配置关闭。
 */
@Service
public class CaptchaService {

    private static final Duration TTL = Duration.ofSeconds(120);

    private final StringRedisTemplate redis;

    public CaptchaService(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public CaptchaVO create() {
        int a = ThreadLocalRandom.current().nextInt(1, 10);
        int b = ThreadLocalRandom.current().nextInt(1, 10);
        String captchaId = UUID.randomUUID().toString().replace("-", "");
        redis.opsForValue().set(MallRedisKeys.captcha(captchaId), String.valueOf(a + b), TTL);
        return new CaptchaVO(captchaId, a + " + " + b + " = ?");
    }

    public void verify(String captchaId, String answer) {
        if (captchaId == null || captchaId.isBlank() || answer == null || answer.isBlank()) {
            throw new BusinessException(400, "请输入验证码答案");
        }
        String key = MallRedisKeys.captcha(captchaId);
        String expected = redis.opsForValue().get(key);
        redis.delete(key);
        if (expected == null) {
            throw new BusinessException(400, "验证码已过期，请刷新后重试");
        }
        if (!expected.equals(answer.trim())) {
            throw new BusinessException(400, "验证码错误");
        }
    }
}
