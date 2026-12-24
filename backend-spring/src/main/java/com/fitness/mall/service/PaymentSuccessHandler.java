package com.fitness.mall.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fitness.mall.entity.MallOrder;
import com.fitness.mall.entity.MallOrderStatusLog;
import com.fitness.mall.entity.MallPayment;
import com.fitness.mall.enums.OrderStatus;
import com.fitness.mall.enums.PaymentStatus;
import com.fitness.mall.mapper.MallOrderMapper;
import com.fitness.mall.mapper.MallOrderStatusLogMapper;
import com.fitness.mall.mapper.MallPaymentMapper;
import com.fitness.mall.mq.MallEvent;
import com.fitness.mall.mq.MallMqConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 支付成功统一入口（Mock 支付、微信回调、主动查单三路共用），依赖 CAS 保证幂等。
 */
@Component
public class PaymentSuccessHandler {

    private static final Logger log = LoggerFactory.getLogger(PaymentSuccessHandler.class);

    private final MallPaymentMapper paymentMapper;
    private final MallOrderMapper orderMapper;
    private final MallOrderStatusLogMapper statusLogMapper;
    private final OutboxService outboxService;

    public PaymentSuccessHandler(MallPaymentMapper paymentMapper, MallOrderMapper orderMapper,
                                 MallOrderStatusLogMapper statusLogMapper, OutboxService outboxService) {
        this.paymentMapper = paymentMapper;
        this.orderMapper = orderMapper;
        this.statusLogMapper = statusLogMapper;
        this.outboxService = outboxService;
    }

    @Transactional
    public void handleSuccess(String payNo, String transactionId) {
        MallPayment payment = paymentMapper.selectOne(new LambdaQueryWrapper<MallPayment>()
                .eq(MallPayment::getPayNo, payNo));
        if (payment == null) {
            log.warn("payment success ignored, payment not found: payNo={}", payNo);
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        int paymentUpdated = paymentMapper.update(null, new LambdaUpdateWrapper<MallPayment>()
                .eq(MallPayment::getId, payment.getId())
                .eq(MallPayment::getStatus, PaymentStatus.WAIT_PAY.name())
                .set(MallPayment::getStatus, PaymentStatus.SUCCESS.name())
                .set(MallPayment::getTransactionId, transactionId)
                .set(MallPayment::getPaidAt, now));
        if (paymentUpdated == 0) {
            log.info("payment already processed or closed: payNo={} status={}", payNo, payment.getStatus());
            return;
        }
        MallOrder order = orderMapper.selectOne(new LambdaQueryWrapper<MallOrder>()
                .eq(MallOrder::getOrderNo, payment.getOrderNo()));
        if (order == null) {
            log.error("payment success but order not found: payNo={} orderNo={}", payNo, payment.getOrderNo());
            return;
        }
        int orderUpdated = orderMapper.update(null, new LambdaUpdateWrapper<MallOrder>()
                .eq(MallOrder::getId, order.getId())
                .eq(MallOrder::getStatus, OrderStatus.WAIT_PAY.name())
                .set(MallOrder::getStatus, OrderStatus.PAID.name())
                .set(MallOrder::getPayTime, now)
                .set(MallOrder::getPayChannel, payment.getChannel())
                .setSql("version = version + 1"));
        if (orderUpdated == 0) {
            log.error("payment success but order not WAIT_PAY (closed or already paid): payNo={} orderNo={} status={}",
                    payNo, order.getOrderNo(), order.getStatus());
            return;
        }
        MallOrderStatusLog statusLog = new MallOrderStatusLog();
        statusLog.setOrderNo(order.getOrderNo());
        statusLog.setFromStatus(OrderStatus.WAIT_PAY.name());
        statusLog.setToStatus(OrderStatus.PAID.name());
        statusLog.setOperator("SYSTEM");
        statusLog.setRemark("支付成功 " + payment.getChannel());
        statusLogMapper.insert(statusLog);
        outboxService.append(MallMqConstants.EXCHANGE, MallMqConstants.RK_ORDER_PAID,
                MallEvent.of(MallMqConstants.TYPE_ORDER_PAID, Map.of("orderNo", order.getOrderNo())));
    }
}
