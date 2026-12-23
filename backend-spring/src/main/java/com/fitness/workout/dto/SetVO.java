package com.fitness.workout.dto;

import java.math.BigDecimal;

public record SetVO(
        Long id,
        Long exerciseId,
        String exerciseName,
        String primaryMuscle,
        Integer setIndex,
        BigDecimal weightKg,
        Integer reps,
        BigDecimal rpe,
        Integer isWarmup,
        Integer restSec
) {
}
