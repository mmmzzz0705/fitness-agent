package com.fitness.workout.dto;

import java.math.BigDecimal;

public record PlanTargetVO(
        Long exerciseId,
        String exerciseName,
        String primaryMuscle,
        Integer targetSets,
        String targetReps,
        BigDecimal targetWeight
) {
}
