package com.fitness.mall.dto;

import java.math.BigDecimal;

public record PreviewItemVO(
        Long skuId,
        Long productId,
        String productName,
        String skuName,
        String imageUrl,
        String productType,
        String virtualType,
        BigDecimal price,
        Integer quantity,
        BigDecimal subtotal) {
}
