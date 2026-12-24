package com.fitness.mall.pay;

import com.fitness.common.BusinessException;
import com.fitness.mall.config.MallProperties;
import com.fitness.mall.entity.MallOrder;
import com.fitness.mall.entity.MallPayment;
import com.fitness.mall.entity.MallRefund;
import com.fitness.mall.enums.PaymentChannel;
import com.wechat.pay.java.core.RSAAutoCertificateConfig;
import com.wechat.pay.java.core.notification.NotificationParser;
import com.wechat.pay.java.core.notification.RequestParam;
import com.wechat.pay.java.service.payments.model.Transaction;
import com.wechat.pay.java.service.payments.nativepay.NativePayService;
import com.wechat.pay.java.service.payments.nativepay.model.Amount;
import com.wechat.pay.java.service.payments.nativepay.model.PrepayRequest;
import com.wechat.pay.java.service.payments.nativepay.model.PrepayResponse;
import com.wechat.pay.java.service.payments.nativepay.model.QueryOrderByOutTradeNoRequest;
import com.wechat.pay.java.service.refund.RefundService;
import com.wechat.pay.java.service.refund.model.AmountReq;
import com.wechat.pay.java.service.refund.model.CreateRequest;
import com.wechat.pay.java.service.refund.model.Status;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Map;

/**
 * 微信支付 V3 Native 扫码实现（基于 wechatpay-java SDK）。
 * 未配置 WECHAT_PAY_ENABLED=true 时不初始化 SDK，避免无商户资料时启动失败。
 */
@Component
public class WechatPayV3Provider implements PaymentProvider {

    private static final Logger log = LoggerFactory.getLogger(WechatPayV3Provider.class);
    private static final DateTimeFormatter RFC3339 = DateTimeFormatter.ISO_OFFSET_DATE_TIME;

    private final MallProperties properties;
    private volatile NativePayService nativePayService;
    private volatile RefundService refundService;
    private volatile NotificationParser notificationParser;

    public WechatPayV3Provider(MallProperties properties) {
        this.properties = properties;
    }

    @Override
    public PaymentChannel channel() {
        return PaymentChannel.WECHAT;
    }

    @Override
    public String prepay(MallPayment payment, MallOrder order) {
        ensureInit();
        MallProperties.Wechat cfg = properties.getPay().getWechat();
        PrepayRequest req = new PrepayRequest();
        req.setAppid(cfg.getAppId());
        req.setMchid(cfg.getMchId());
        req.setDescription("Fitness Agent 订单 " + order.getOrderNo());
        req.setOutTradeNo(payment.getPayNo());
        req.setNotifyUrl(cfg.getNotifyUrl());
        if (order.getExpireTime() != null) {
            req.setTimeExpire(order.getExpireTime().atOffset(ZoneOffset.ofHours(8)).format(RFC3339));
        }
        Amount amount = new Amount();
        amount.setTotal(toFen(payment.getAmount()));
        amount.setCurrency("CNY");
        req.setAmount(amount);
        try {
            PrepayResponse resp = nativePayService.prepay(req);
            return resp.getCodeUrl();
        } catch (Exception e) {
            log.error("wechat prepay failed payNo={}", payment.getPayNo(), e);
            throw new BusinessException(500, "微信支付下单失败，请稍后重试");
        }
    }

    @Override
    public String queryPaidTransactionId(String payNo) {
        ensureInit();
        try {
            QueryOrderByOutTradeNoRequest req = new QueryOrderByOutTradeNoRequest();
            req.setMchid(properties.getPay().getWechat().getMchId());
            req.setOutTradeNo(payNo);
            Transaction tx = nativePayService.queryOrderByOutTradeNo(req);
            if (tx.getTradeState() == Transaction.TradeStateEnum.SUCCESS) {
                return tx.getTransactionId();
            }
            return null;
        } catch (Exception e) {
            log.error("wechat query failed payNo={}", payNo, e);
            throw new BusinessException(500, "微信查单失败，请稍后重试");
        }
    }

    @Override
    public String refund(MallRefund refund, MallPayment payment) {
        ensureInit();
        CreateRequest req = new CreateRequest();
        req.setOutTradeNo(payment.getPayNo());
        req.setOutRefundNo(refund.getRefundNo());
        req.setReason(refund.getReason());
        int refundFen = toFen(refund.getAmount());
        AmountReq amount = new AmountReq();
        amount.setRefund((long) refundFen);
        amount.setTotal((long) toFen(payment.getAmount()));
        amount.setCurrency("CNY");
        req.setAmount(amount);
        try {
            com.wechat.pay.java.service.refund.model.Refund resp = refundService.create(req);
            if (resp.getStatus() == Status.SUCCESS || resp.getStatus() == Status.PROCESSING) {
                return resp.getRefundId();
            }
            throw new BusinessException(500, "微信退款失败：" + resp.getStatus());
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("wechat refund failed refundNo={}", refund.getRefundNo(), e);
            throw new BusinessException(500, "微信退款请求失败，请稍后重试");
        }
    }

    @Override
    public PayNotifyResult parseNotify(String body, Map<String, String> headers) {
        ensureInit();
        RequestParam requestParam = new RequestParam.Builder()
                .serialNumber(header(headers, "wechatpay-serial"))
                .nonce(header(headers, "wechatpay-nonce"))
                .signature(header(headers, "wechatpay-signature"))
                .timestamp(header(headers, "wechatpay-timestamp"))
                .signType(header(headers, "wechatpay-signature-type") == null
                        ? "WECHATPAY2-SHA256-RSA2048" : header(headers, "wechatpay-signature-type"))
                .body(body)
                .build();
        try {
            Transaction tx = notificationParser.parse(requestParam, Transaction.class);
            if (tx.getTradeState() != Transaction.TradeStateEnum.SUCCESS) {
                throw new BusinessException(400, "支付状态非成功");
            }
            int total = tx.getAmount() == null || tx.getAmount().getTotal() == null ? 0 : tx.getAmount().getTotal();
            return new PayNotifyResult(tx.getOutTradeNo(), tx.getTransactionId(), total);
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.warn("wechat notify verify/parse failed: {}", e.getMessage());
            throw new BusinessException(400, "回调验签失败");
        }
    }

    private void ensureInit() {
        if (nativePayService != null) {
            return;
        }
        synchronized (this) {
            if (nativePayService != null) {
                return;
            }
            MallProperties.Wechat cfg = properties.getPay().getWechat();
            if (!cfg.isEnabled() || isBlank(cfg.getAppId()) || isBlank(cfg.getMchId())
                    || isBlank(cfg.getApiV3Key()) || isBlank(cfg.getMerchantSerialNo())
                    || isBlank(cfg.getPrivateKeyPath()) || isBlank(cfg.getNotifyUrl())) {
                throw new BusinessException(400, "微信支付未配置，请设置 WECHAT_PAY_* 环境变量");
            }
            try {
                RSAAutoCertificateConfig config = new RSAAutoCertificateConfig.Builder()
                        .merchantId(cfg.getMchId())
                        .privateKeyFromPath(cfg.getPrivateKeyPath())
                        .merchantSerialNumber(cfg.getMerchantSerialNo())
                        .apiV3Key(cfg.getApiV3Key())
                        .build();
                nativePayService = new NativePayService.Builder().config(config).build();
                refundService = new RefundService.Builder().config(config).build();
                notificationParser = new NotificationParser(config);
            } catch (Exception e) {
                log.error("init wechat pay config failed", e);
                throw new BusinessException(500, "微信支付初始化失败，请检查商户配置");
            }
        }
    }

    private static int toFen(BigDecimal yuan) {
        return yuan.setScale(2, RoundingMode.HALF_UP).movePointRight(2).intValueExact();
    }

    private static String header(Map<String, String> headers, String name) {
        if (headers == null) {
            return null;
        }
        for (Map.Entry<String, String> e : headers.entrySet()) {
            if (e.getKey() != null && e.getKey().equalsIgnoreCase(name)) {
                return e.getValue();
            }
        }
        return null;
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
