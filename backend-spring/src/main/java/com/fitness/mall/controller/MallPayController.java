package com.fitness.mall.controller;

import com.fitness.common.BusinessException;
import com.fitness.mall.service.PaymentService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 支付回调（微信支付 V3 要求：成功返回 200 + code=SUCCESS；失败返回非 2xx + code=FAIL）。
 * 路径在 SecurityConfig 中放行，安全由验签保证。
 */
@RestController
@RequestMapping("/api/v1/mall/pay")
public class MallPayController {

    private static final Logger log = LoggerFactory.getLogger(MallPayController.class);

    private final PaymentService paymentService;

    public MallPayController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping("/wechat/notify")
    public ResponseEntity<Map<String, String>> wechatNotify(@RequestBody String body,
                                                            @RequestHeader Map<String, String> headers) {
        try {
            paymentService.handleWechatNotify(body, headers);
            return ResponseEntity.ok(Map.of("code", "SUCCESS", "message", "成功"));
        } catch (BusinessException e) {
            log.warn("wechat notify rejected: {}", e.getMessage());
            return ResponseEntity.status(500).body(Map.of("code", "FAIL", "message", e.getMessage()));
        } catch (Exception e) {
            log.error("wechat notify error", e);
            return ResponseEntity.status(500).body(Map.of("code", "FAIL", "message", "处理失败"));
        }
    }
}
