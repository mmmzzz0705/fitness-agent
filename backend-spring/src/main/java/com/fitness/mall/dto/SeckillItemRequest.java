package com.fitness.mall.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record SeckillItemRequest(
        Long id,
        @NotNull Long skuId,
        @NotNull @DecimalMin("0.01") BigDecimal seckillPrice,
        @NotNull @Min(1) Integer stock,
        @NotNull @Min(1) Integer limitPerUser,
        Integer sortOrder,
        Integer status) {
}
