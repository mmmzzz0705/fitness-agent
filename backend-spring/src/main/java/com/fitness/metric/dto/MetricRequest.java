package com.fitness.metric.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;

import java.math.BigDecimal;
import java.time.LocalDate;

public record MetricRequest(
        LocalDate recordDate,
        @DecimalMin("20") @DecimalMax("500") BigDecimal weightKg,
        @DecimalMin("1") @DecimalMax("80") BigDecimal bodyFatPct
) {
}
