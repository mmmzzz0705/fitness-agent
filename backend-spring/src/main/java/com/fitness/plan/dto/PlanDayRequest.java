package com.fitness.plan.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import java.util.List;

public record PlanDayRequest(
        @Min(1) @Max(7) Integer dayIndex,
        @Min(1) @Max(7) Integer dayOfWeek,
        @Size(max = 100) String title,
        Boolean isRest,
        @Size(max = 255) String notes,
        @jakarta.validation.Valid List<PlanExerciseRequest> exercises
) {
}
