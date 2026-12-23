package com.fitness.plan.dto;

import jakarta.validation.constraints.NotBlank;

import java.time.LocalDate;
import java.util.List;

public record PlanRequest(
        @NotBlank String name,
        String goal,
        Integer weeks,
        LocalDate startDate,
        LocalDate endDate,
        String description,
        List<PlanDayRequest> days
) {
}
