package com.fitness.mall.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fitness.common.BusinessException;
import com.fitness.mall.config.MallProperties;
import com.fitness.mall.dto.PayResultVO;
import com.fitness.mall.dto.PaymentStatusVO;
import com.fitness.mall.entity.MallOrder;
import com.fitness.mall.entity.MallPayNotifyLog;
import com.fitness.mall.entity.MallPayment;
import com.fitness.mall.enums.OrderStatus;
import com.fitness.mall.enums.PaymentChannel;
import com.fitness.mall.enums.PaymentStatus;
import com.fitness.mall.mapper.MallOrderMapper;
import com.fitness.mall.mapper.MallPayNotifyLogMapper;
import com.fitness.mall.mapper.MallPaymentMapper;
import com.fitness.mall.pay.PayNotifyResult;
import com.fitness.mall.pay.PaymentProvider;
import com.fitness.mall.pay.PaymentProviderRegistry;
import com.fitness.mall.support.MallNoGenerator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.Map;

/**
 * 支付编排：发起支付（预支付）、Mock 支付、查单同步、微信回调处理。支付成功的状态流转统一由
 * {@link PaymentSuccessHandler} 完成，保证三路入口幂等。
 */
@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    private final MallPaymentMapper paymentMapper;
    private final MallOrderMapper orderMapper;
    private final MallPayNotifyLogMapper notifyLogMapper;
    private final PaymentProviderRegistry providerRegistry;
    private final PaymentSuccessHandler successHandler;
    private final MallProperties properties;

    public PaymentService(MallPaymentMapper paymentMapper, MallOrderMapper orderMapper,
                          MallPayNotifyLogMapper notifyLogMapper, PaymentProviderRegistry providerRegistry,
                          PaymentSuccessHandler successHandler, MallProperties properties) {
        this.paymentMapper = paymentMapper;
        this.orderMapper = orderMapper;
        this.notifyLogMapper = notifyLogMapper;
        this.providerRegistry = providerRegistry;
        this.successHandler = successHandler;
        this.properties = properties;
    }

    @Transactional
    public PayResultVO prepay(Long userId, String orderNo, String channelStr) {
        PaymentChannel channel = parseChannel(channelStr);
        checkChannelEnabled(channel);
        MallOrder order = orderMapper.selectOne(new LambdaQueryWrapper<MallOrder>().eq(MallOrder::getOrderNo, orderNo));
        if (order == null) {
            throw new BusinessException(404, "订单不存在");
        }
        if (!userId.equals(order.getUserId())) {
            throw new BusinessException(403, "无权操作该订单");
        }
        if (!OrderStatus.WAIT_PAY.name().equals(order.getStatus())) {
            throw new BusinessException(409, "订单当前状态不可支付");
        }
        if (order.getExpireTime() != null && order.getExpireTime().isBefore(LocalDateTime.now())) {
            throw new BusinessException(409, "订单已超时，请重新下单");
        }
        MallPayment payment = paymentMapper.selectOne(new LambdaQueryWrapper<MallPayment>()
                .eq(MallPayment::getOrderNo, orderNo)
                .eq(MallPayment::getChannel, channel.name())
                .eq(MallPayment::getStatus, PaymentStatus.WAIT_PAY.name())
                .orderByDesc(MallPayment::getId).last("LIMIT 1"));
        if (payment == null) {
            payment = new MallPayment();
            payment.setPayNo(MallNoGenerator.payNo());
            payment.setOrderId(order.getId());
            payment.setOrderNo(order.getOrderNo());
            payment.setUserId(userId);
            payment.setChannel(channel.name());
            payment.setAmount(order.getPayAmount());
            payment.setStatus(PaymentStatus.WAIT_PAY.name());
            paymentMapper.insert(payment);
        }
        if (!channel.name().equals(order.getPayChannel())) {
            orderMapper.update(null, new LambdaUpdateWrapper<MallOrder>()
                    .eq(MallOrder::getId, order.getId())
                    .set(MallOrder::getPayChannel, channel.name()));
        }
        String codeUrl = payment.getCodeUrl();
        PaymentProvider provider = providerRegistry.get(channel);
        if (codeUrl == null || codeUrl.isBlank()) {
            codeUrl = provider.prepay(payment, order);
            if (codeUrl != null && !codeUrl.isBlank()) {
                payment.setCodeUrl(codeUrl);
                paymentMapper.updateById(payment);
            }
        }
        return new PayResultVO(payment.getPayNo(), order.getOrderNo(), channel.name(),
                payment.getAmount(), payment.getStatus(), codeUrl, channel == PaymentChannel.MOCK);
    }

    public void mockPay(Long userId, String payNo) {
        if (!properties.getPay().isMockEnabled()) {
            throw new BusinessException(403, "模拟支付未开启");
        }
        MallPayment payment = requireOwnedPayment(userId, payNo);
        if (payment.getChannel() == null || !PaymentChannel.MOCK.name().equals(payment.getChannel())) {
            throw new BusinessException(400, "该支付单不是模拟支付");
        }
        if (PaymentStatus.SUCCESS.name().equals(payment.getStatus())) {
            return;
        }
        if (!PaymentStatus.WAIT_PAY.name().equals(payment.getStatus())) {
            throw new BusinessException(409, "支付单已关闭，请重新下单");
        }
        successHandler.handleSuccess(payNo, "MOCK-" + payNo);
    }

    public PaymentStatusVO syncPayment(Long userId, String payNo) {
        MallPayment payment = requireOwnedPayment(userId, payNo);
        if (PaymentStatus.WAIT_PAY.name().equals(payment.getStatus())
                && PaymentChannel.WECHAT.name().equals(payment.getChannel())) {
            PaymentProvider provider = providerRegistry.get(PaymentChannel.WECHAT);
            String transactionId = provider.queryPaidTransactionId(payNo);
            if (transactionId != null) {
                successHandler.handleSuccess(payNo, transactionId);
                payment = paymentMapper.selectById(payment.getId());
            }
        }
        return new PaymentStatusVO(payment.getPayNo(), payment.getOrderNo(), payment.getChannel(),
                payment.getAmount(), payment.getStatus());
    }

    /** 微信支付 V3 回调：验签解密 + 金额校验 + 幂等处理；异常上抛由 Controller 返回 FAIL */
    public void handleWechatNotify(String body, Map<String, String> headers) {
        MallPayNotifyLog logRow = new MallPayNotifyLog();
        logRow.setChannel(PaymentChannel.WECHAT.name());
        logRow.setRawBody(body);
        logRow.setSignatureValid(0);
        logRow.setProcessed(0);
        notifyLogMapper.insert(logRow);
        try {
            PaymentProvider provider = providerRegistry.get(PaymentChannel.WECHAT);
            PayNotifyResult result = provider.parseNotify(body, headers);
            logRow.setPayNo(result.payNo());
            logRow.setSignatureValid(1);
            MallPayment payment = paymentMapper.selectOne(new LambdaQueryWrapper<MallPayment>()
                    .eq(MallPayment::getPayNo, result.payNo()));
            if (payment == null) {
                throw new BusinessException(404, "支付单不存在");
            }
            logRow.setOrderNo(payment.getOrderNo());
            int expectedFen = payment.getAmount().setScale(2, RoundingMode.HALF_UP).movePointRight(2).intValueExact();
            if (expectedFen != result.amountFen()) {
                throw new BusinessException(400, "回调金额与支付单不一致");
            }
            successHandler.handleSuccess(payment.getPayNo(), result.transactionId());
            logRow.setProcessed(1);
            notifyLogMapper.updateById(logRow);
        } catch (RuntimeException e) {
            log.warn("wechat notify handle failed: {}", e.getMessage());
            logRow.setErrorMsg(truncate(e.getMessage(), 300));
            notifyLogMapper.updateById(logRow);
            throw e;
        }
    }

    private PaymentChannel parseChannel(String channelStr) {
        try {
            return PaymentChannel.valueOf(channelStr);
        } catch (Exception e) {
            throw new BusinessException(400, "不支持的支付渠道");
        }
    }

    private void checkChannelEnabled(PaymentChannel channel) {
        if (channel == PaymentChannel.MOCK && !properties.getPay().isMockEnabled()) {
            throw new BusinessException(400, "模拟支付未开启");
        }
        if (channel == PaymentChannel.WECHAT && !properties.getPay().getWechat().isEnabled()) {
            throw new BusinessException(400, "微信支付未配置");
        }
    }

    private MallPayment requireOwnedPayment(Long userId, String payNo) {
        MallPayment payment = paymentMapper.selectOne(new LambdaQueryWrapper<MallPayment>()
                .eq(MallPayment::getPayNo, payNo));
        if (payment == null) {
            throw new BusinessException(404, "支付单不存在");
        }
        if (!userId.equals(payment.getUserId())) {
            throw new BusinessException(403, "无权操作该支付单");
        }
        return payment;
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() <= max ? s : s.substring(0, max);
    }
}
