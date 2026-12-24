package com.fitness.mall.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record CouponVO(
        Long id,
        Long templateId,
        String name,
        String type,
        BigDecimal thresholdAmount,
        BigDecimal discountAmount,
        BigDecimal discountRate,
        BigDecimal maxDiscount,
        String status,
        String orderNo,
        LocalDateTime expireTime,
        BigDecimal discount) {
}
