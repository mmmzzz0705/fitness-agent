package com.fitness.mall.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record CouponTemplateRequest(
        @NotBlank @Size(max = 80) String name,
        @NotBlank String type,
        @DecimalMin("0.00") BigDecimal thresholdAmount,
        @DecimalMin("0.00") BigDecimal discountAmount,
        BigDecimal discountRate,
        @DecimalMin("0.00") BigDecimal maxDiscount,
        @Min(0) Integer total,
        @Min(1) Integer perUserLimit,
        @Min(1) Integer validDays,
        @NotNull LocalDateTime startTime,
        @NotNull LocalDateTime endTime,
        Integer status) {
}
