package com.fitness.mall.enums;

/**
 * 子订单状态（履约维度）。
 * 实物：WAIT_SHIP -> SHIPPED -> COMPLETED
 * 虚拟：WAIT_FULFILL -> FULFILLED
 * 售后：WAIT_SHIP/COMPLETED/WAIT_FULFILL/FULFILLED -> REFUNDING -> REFUNDED
 * 未支付取消：WAIT_SHIP/WAIT_FULFILL -> CANCELLED
 */
public enum SubOrderStatus {
    WAIT_SHIP,
    SHIPPED,
    COMPLETED,
    WAIT_FULFILL,
    FULFILLED,
    REFUNDING,
    REFUNDED,
    CANCELLED
}
