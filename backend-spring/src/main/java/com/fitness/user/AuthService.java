package com.fitness.user;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fitness.common.BusinessException;
import com.fitness.security.JwtUtil;
import com.fitness.user.dto.AuthResponse;
import com.fitness.user.dto.LoginRequest;
import com.fitness.user.dto.RegisterRequest;
import com.fitness.user.dto.UserVO;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Duration;

@Service
public class AuthService {

    private static final int MAX_FAIL = 5;
    private static final int MAX_IP_FAIL = 30;
    private static final Duration FAIL_WINDOW = Duration.ofMinutes(5);

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final StringRedisTemplate redis;

    public AuthService(UserMapper userMapper, PasswordEncoder passwordEncoder, JwtUtil jwtUtil,
                       StringRedisTemplate redis) {
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtil = jwtUtil;
        this.redis = redis;
    }

    public AuthResponse register(RegisterRequest req) {
        Long count = userMapper.selectCount(
                new LambdaQueryWrapper<User>().eq(User::getUsername, req.username()));
        if (count != null && count > 0) {
            throw new BusinessException(409, "用户名已存在");
        }
        User user = new User();
        user.setUsername(req.username());
        user.setPasswordHash(passwordEncoder.encode(req.password()));
        user.setNickname(req.nickname() == null || req.nickname().isBlank()
                ? req.username() : req.nickname());
        user.setRole("USER");
        userMapper.insert(user);
        return buildAuthResponse(user);
    }

    public AuthResponse login(LoginRequest req, String clientIp) {
        String ip = (clientIp == null || clientIp.isBlank()) ? "unknown" : clientIp.trim();
        String ipLockKey = "login:iplock:" + ip;
        String ipFailKey = "login:ipfail:" + ip;
        String lockKey = "login:lock:" + ip + ":" + req.username();
        String failKey = "login:fail:" + ip + ":" + req.username();

        // 连续失败 5 次锁定 5 分钟（按 IP+账号隔离，避免攻击者用他人用户名打满锁定）
        if (isLocked(ipLockKey)) {
            throw new BusinessException(429, "登录尝试过于频繁，请 " + lockMinutesLeft(ipLockKey) + " 分钟后再试");
        }
        if (isLocked(lockKey)) {
            throw new BusinessException(429, "登录失败次数过多，请 " + lockMinutesLeft(lockKey) + " 分钟后再试");
        }

        User user = userMapper.selectOne(
                new LambdaQueryWrapper<User>().eq(User::getUsername, req.username()));
        if (user == null || !passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            recordFailure(failKey, lockKey, MAX_FAIL);
            recordFailure(ipFailKey, ipLockKey, MAX_IP_FAIL);
            if (isLocked(lockKey) || isLocked(ipLockKey)) {
                throw new BusinessException(429, "登录失败次数过多，请 5 分钟后再试");
            }
            throw new BusinessException(401, "用户名或密码错误");
        }
        clearFailures(failKey);
        return buildAuthResponse(user);
    }

    public UserVO me(Long userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(404, "用户不存在");
        }
        return toVO(user);
    }

    private AuthResponse buildAuthResponse(User user) {
        String token = jwtUtil.generate(user.getId(), user.getUsername());
        return new AuthResponse(token, toVO(user));
    }

    private UserVO toVO(User user) {
        return new UserVO(user.getId(), user.getUsername(), user.getNickname(), user.getAvatarUrl(), user.getRole());
    }

    private boolean isLocked(String lockKey) {
        try {
            return Boolean.TRUE.equals(redis.hasKey(lockKey));
        } catch (Exception e) {
            return false;
        }
    }

    private long lockMinutesLeft(String lockKey) {
        try {
            Long ttl = redis.getExpire(lockKey);
            return ttl != null && ttl > 0 ? (ttl + 59) / 60 : 5;
        } catch (Exception e) {
            return 5;
        }
    }

    private void recordFailure(String failKey, String lockKey, int maxFail) {
        try {
            Long count = redis.opsForValue().increment(failKey);
            if (count != null && count == 1) {
                redis.expire(failKey, FAIL_WINDOW);
            }
            if (count != null && count >= maxFail) {
                redis.opsForValue().set(lockKey, "1", FAIL_WINDOW);
                redis.delete(failKey);
            }
        } catch (Exception ignored) {
            // Redis 异常时不做限流
        }
    }

    private void clearFailures(String failKey) {
        try {
            redis.delete(failKey);
        } catch (Exception ignored) {
        }
    }
}
