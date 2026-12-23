package com.fitness.workout.dto;

import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record UpdateSetRequest(
        @NotNull Integer reps,
        BigDecimal weightKg,
        BigDecimal rpe,
        Integer isWarmup,
        Integer restSec
) {
}
