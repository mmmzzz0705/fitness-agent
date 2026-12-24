package com.fitness.mall.enums;

public enum CouponType {
    /** 满减：满足门槛减固定金额 */
    FULL_REDUCTION,
    /** 无门槛立减 */
    NO_THRESHOLD,
    /** 折扣：按折扣率减免，可封顶 */
    DISCOUNT
}
