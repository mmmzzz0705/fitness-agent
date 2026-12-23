package com.fitness.plan.dto;

import java.util.List;

public record PlanDayRequest(
        Integer dayIndex,
        Integer dayOfWeek,
        String title,
        Boolean isRest,
        String notes,
        List<PlanExerciseRequest> exercises
) {
}
