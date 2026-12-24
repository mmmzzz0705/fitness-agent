package com.fitness.mall.pay;

import com.fitness.common.BusinessException;
import com.fitness.mall.entity.MallOrder;
import com.fitness.mall.entity.MallPayment;
import com.fitness.mall.entity.MallRefund;
import com.fitness.mall.enums.PaymentChannel;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 本地模拟支付：预支付不产生二维码，由前端调用 mock-pay 触发成功。
 */
@Component
public class MockPayProvider implements PaymentProvider {

    @Override
    public PaymentChannel channel() {
        return PaymentChannel.MOCK;
    }

    @Override
    public String prepay(MallPayment payment, MallOrder order) {
        return null;
    }

    @Override
    public String queryPaidTransactionId(String payNo) {
        return null;
    }

    @Override
    public String refund(MallRefund refund, MallPayment payment) {
        return "MOCKREFUND-" + refund.getRefundNo();
    }

    @Override
    public PayNotifyResult parseNotify(String body, Map<String, String> headers) {
        throw new BusinessException(400, "模拟支付不支持回调");
    }
}
