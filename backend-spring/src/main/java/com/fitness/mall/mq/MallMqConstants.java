package com.fitness.mall.mq;

/**
 * 商城 RabbitMQ 拓扑与路由键约定。
 */
public final class MallMqConstants {

    private MallMqConstants() {
    }

    public static final String EXCHANGE = "mall.exchange";
    public static final String DLX_EXCHANGE = "mall.dlx.exchange";
    public static final String DLX_QUEUE = "mall.dlx.queue";
    public static final String DLX_ROUTING_KEY = "mall.dead";

    public static final String QUEUE_ORDER_CREATE = "mall.order.create.queue";
    public static final String QUEUE_ORDER_DELAY_5M = "mall.order.delay.5m.queue";
    public static final String QUEUE_ORDER_DELAY_30M = "mall.order.delay.30m.queue";
    public static final String QUEUE_ORDER_CLOSE = "mall.order.close.queue";
    public static final String QUEUE_ORDER_PAID = "mall.order.paid.queue";

    public static final String RK_ORDER_CREATE = "mall.order.create";
    public static final String RK_ORDER_CLOSE_DELAY_5M = "mall.order.close.delay.5m";
    public static final String RK_ORDER_CLOSE_DELAY_30M = "mall.order.close.delay.30m";
    public static final String RK_ORDER_CLOSE = "mall.order.close";
    public static final String RK_ORDER_PAID = "mall.order.paid";

    public static final String TYPE_SECKILL_ORDER_CREATE = "SECKILL_ORDER_CREATE";
    public static final String TYPE_ORDER_CLOSE = "ORDER_CLOSE";
    public static final String TYPE_ORDER_PAID = "ORDER_PAID";
}
