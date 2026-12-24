package com.fitness.mall.enums;

/**
 * 主订单状态（支付维度）。履约进度看子订单。
 * WAIT_PAY -> PAID -> COMPLETED
 * WAIT_PAY -> CANCELLED（超时/主动取消）
 * PAID/COMPLETED -> REFUNDED（全部子订单退款成功）
 */
public enum OrderStatus {
    WAIT_PAY,
    PAID,
    COMPLETED,
    CANCELLED,
    REFUNDED
}
