package com.fitness.workout.dto;

import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record AddSetRequest(
        @NotNull Long exerciseId,
        @NotNull Integer reps,
        BigDecimal weightKg,
        BigDecimal rpe,
        Integer isWarmup,
        Integer restSec
) {
}
