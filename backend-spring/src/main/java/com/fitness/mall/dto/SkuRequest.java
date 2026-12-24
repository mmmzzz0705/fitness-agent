package com.fitness.mall.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record SkuRequest(
        Long id,
        @NotBlank @Size(max = 100) String name,
        String spec,
        @NotNull @DecimalMin("0.01") BigDecimal price,
        @DecimalMin("0.00") BigDecimal originalPrice,
        @NotNull @Min(0) Integer stock,
        @Size(max = 500) String imageUrl,
        Integer status) {
}
