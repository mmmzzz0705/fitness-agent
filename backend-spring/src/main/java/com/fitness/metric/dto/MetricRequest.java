package com.fitness.metric.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record MetricRequest(
        LocalDate recordDate,
        BigDecimal weightKg,
        BigDecimal bodyFatPct
) {
}
