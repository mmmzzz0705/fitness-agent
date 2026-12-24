package com.fitness.mall.pay;

import com.fitness.mall.entity.MallOrder;
import com.fitness.mall.entity.MallPayment;
import com.fitness.mall.entity.MallRefund;
import com.fitness.mall.enums.PaymentChannel;

import java.util.Map;

/**
 * 支付渠道抽象：Mock 与微信支付 V3 共用同一套订单状态机与幂等入口。
 */
public interface PaymentProvider {

    PaymentChannel channel();

    /** 预支付：微信 Native 返回 code_url；Mock 返回 null */
    String prepay(MallPayment payment, MallOrder order);

    /** 主动查单：已支付返回渠道交易号，未支付返回 null */
    String queryPaidTransactionId(String payNo);

    /** 退款：返回渠道退款单号（成功或已受理） */
    String refund(MallRefund refund, MallPayment payment);

    /** 解析并验签回调；验签失败或状态非成功抛 BusinessException */
    PayNotifyResult parseNotify(String body, Map<String, String> headers);
}
