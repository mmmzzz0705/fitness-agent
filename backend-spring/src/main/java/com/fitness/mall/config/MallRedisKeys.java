package com.fitness.mall.config;

/**
 * 商城 Redis key 规范（统一前缀 mall:，避免与登录限流 / Agent 限流 key 冲突）。
 */
public final class MallRedisKeys {

    private MallRedisKeys() {
    }

    /** 商品详情缓存：String(JSON) */
    public static String product(Long productId) {
        return "mall:product:" + productId;
    }

    /** SKU 缓存：String(JSON) */
    public static String sku(Long skuId) {
        return "mall:sku:" + skuId;
    }

    /** 秒杀活动库存：String(int)，秒杀期间以此为准 */
    public static String seckillStock(Long itemId) {
        return "mall:seckill:stock:" + itemId;
    }

    /** 秒杀用户已购数量：Hash(userId -> quantity) */
    public static String seckillUser(Long itemId) {
        return "mall:seckill:user:" + itemId;
    }

    /** 秒杀动态路径 token：String */
    public static String seckillPath(Long sessionId) {
        return "mall:seckill:path:" + sessionId;
    }

    /** 秒杀异步下单结果：String(orderNo / PENDING / FAIL:xxx)，客户端轮询 */
    public static String seckillResult(String requestId) {
        return "mall:seckill:result:" + requestId;
    }

    /** 下单幂等 token：String，SET NX EX */
    public static String idempotent(Long userId, String requestId) {
        return "mall:idem:" + userId + ":" + requestId;
    }

    /** 滑动窗口限流：ZSET */
    public static String rateLimit(String scope, String id) {
        return "mall:ratelimit:" + scope + ":" + id;
    }

    /** 验证码答案：String，一次性 */
    public static String captcha(String captchaId) {
        return "mall:captcha:" + captchaId;
    }

    public static final String BLACKLIST_USER = "mall:blacklist:user";
    public static final String BLACKLIST_IP = "mall:blacklist:ip";
}
