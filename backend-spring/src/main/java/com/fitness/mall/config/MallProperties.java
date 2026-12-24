package com.fitness.mall.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;

/**
 * 商城配置（application.yml -> fitness.mall）。
 */
@Data
@ConfigurationProperties(prefix = "fitness.mall")
public class MallProperties {

    private Freight freight = new Freight();
    private Order order = new Order();
    private Seckill seckill = new Seckill();
    private Pay pay = new Pay();

    @Data
    public static class Freight {
        /** 固定运费 */
        private BigDecimal fixed = new BigDecimal("8.00");
        /** 满额包邮门槛 */
        private BigDecimal freeThreshold = new BigDecimal("99.00");
    }

    @Data
    public static class Order {
        /** 普通订单支付超时（分钟） */
        private int normalExpireMinutes = 30;
        /** 秒杀订单支付超时（分钟） */
        private int seckillExpireMinutes = 5;
    }

    @Data
    public static class Seckill {
        /** 是否要求验证码/答题（压测时可关） */
        private boolean captchaEnabled = false;
        private RateLimit rateLimit = new RateLimit();
    }

    @Data
    public static class RateLimit {
        /** 是否启用限流（压测时可关闭；生产保持 true） */
        private boolean enabled = true;
        /** 每用户 10 秒内最多请求次数 */
        private int userPer10s = 5;
        /** 每 IP 10 秒内最多请求次数 */
        private int ipPer10s = 50;
    }

    @Data
    public static class Pay {
        /** 是否启用 mock 支付（本地/演示） */
        private boolean mockEnabled = true;
        private Wechat wechat = new Wechat();
    }

    @Data
    public static class Wechat {
        private boolean enabled = false;
        private String appId;
        private String mchId;
        private String apiV3Key;
        private String merchantSerialNo;
        private String privateKeyPath;
        private String notifyUrl;
    }
}
