package com.fitness.plan.dto;

import java.math.BigDecimal;

public record PlanExerciseVO(
        Long id,
        Long exerciseId,
        String exerciseName,
        String primaryMuscle,
        Integer sortOrder,
        Integer targetSets,
        String targetReps,
        BigDecimal targetWeight,
        Integer restSec,
        String notes
) {
}
