package com.fitness.mall.mq;

import java.util.UUID;

/**
 * 商城 MQ 消息统一信封：eventId 用于消费幂等，type 用于路由到处理器，payload 为业务数据。
 */
public record MallEvent(String eventId, String type, Object payload, long occurredAt) {

    public static MallEvent of(String type, Object payload) {
        return new MallEvent(UUID.randomUUID().toString().replace("-", ""), type, payload, System.currentTimeMillis());
    }
}
