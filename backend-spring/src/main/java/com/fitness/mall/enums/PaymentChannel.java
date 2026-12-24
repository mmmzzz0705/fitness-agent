package com.fitness.mall.enums;

public enum PaymentChannel {
    /** 本地模拟支付：创建支付单后由前端调用 mock-pay 触发成功 */
    MOCK,
    /** 微信支付 V3 Native 扫码 */
    WECHAT
}
