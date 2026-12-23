package com.fitness.plan.dto;

import java.math.BigDecimal;

public record PlanExerciseRequest(
        Long exerciseId,
        Integer targetSets,
        String targetReps,
        BigDecimal targetWeight,
        Integer restSec,
        String notes
) {
}
