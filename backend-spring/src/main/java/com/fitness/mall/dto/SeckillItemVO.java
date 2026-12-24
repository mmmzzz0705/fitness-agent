package com.fitness.mall.dto;

import java.math.BigDecimal;

public record SeckillItemVO(
        Long id,
        Long skuId,
        Long productId,
        String productName,
        String skuName,
        String imageUrl,
        String productType,
        BigDecimal originalPrice,
        BigDecimal seckillPrice,
        Integer stock,
        Integer sold,
        Long remaining,
        Integer limitPerUser) {
}
