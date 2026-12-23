package com.fitness.plan.dto;

import java.util.List;

public record PlanDayVO(
        Long id,
        Integer dayIndex,
        Integer dayOfWeek,
        String title,
        Boolean isRest,
        String notes,
        List<PlanExerciseVO> exercises
) {
}
