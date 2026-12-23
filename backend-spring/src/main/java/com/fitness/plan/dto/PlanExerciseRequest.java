package com.fitness.plan.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record PlanExerciseRequest(
        Long exerciseId,
        @Min(1) @Max(20) Integer targetSets,
        @Size(max = 20) String targetReps,
        @DecimalMin("0") @DecimalMax("2000") BigDecimal targetWeight,
        @Min(0) @Max(3600) Integer restSec,
        @Size(max = 255) String notes
) {
}
