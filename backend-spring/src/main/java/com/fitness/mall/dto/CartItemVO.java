package com.fitness.mall.dto;

import java.math.BigDecimal;

public record CartItemVO(
        Long id,
        Long skuId,
        Long productId,
        String productName,
        String skuName,
        String imageUrl,
        BigDecimal price,
        Integer stock,
        Integer quantity,
        Integer checked,
        String productType,
        String virtualType,
        boolean valid,
        BigDecimal subtotal) {
}
