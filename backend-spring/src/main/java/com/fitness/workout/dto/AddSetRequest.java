package com.fitness.workout.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record AddSetRequest(
        @NotNull Long exerciseId,
        @NotNull @Min(1) @Max(1000) Integer reps,
        @DecimalMin("0") @DecimalMax("2000") BigDecimal weightKg,
        @DecimalMin("0") @DecimalMax("10") BigDecimal rpe,
        @Min(0) @Max(1) Integer isWarmup,
        @Min(0) @Max(3600) Integer restSec
) {
}
