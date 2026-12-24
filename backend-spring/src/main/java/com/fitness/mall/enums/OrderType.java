package com.fitness.mall.enums;

public enum OrderType {
    /** 普通商城订单：DB 条件更新扣库存 */
    NORMAL,
    /** 秒杀订单：Redis 预扣为准 + 异步落库 */
    SECKILL
}
