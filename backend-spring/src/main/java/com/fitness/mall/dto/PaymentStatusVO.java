package com.fitness.mall.dto;

import java.math.BigDecimal;

public record PaymentStatusVO(
        String payNo,
        String orderNo,
        String channel,
        BigDecimal amount,
        String status) {
}
