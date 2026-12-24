package com.fitness.mall.dto;

import java.math.BigDecimal;
import java.util.List;

public record OrderPreviewVO(
        BigDecimal goodsAmount,
        BigDecimal freightAmount,
        BigDecimal discountAmount,
        BigDecimal payAmount,
        List<PreviewItemVO> items,
        List<CouponVO> availableCoupons) {
}
