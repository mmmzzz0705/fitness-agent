package com.fitness.mall.dto;

import java.math.BigDecimal;

public record PayResultVO(
        String payNo,
        String orderNo,
        String channel,
        BigDecimal amount,
        String status,
        String codeUrl,
        boolean mock) {
}
