package com.fitness.plan.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

public record PlanRequest(
        @NotBlank @Size(max = 100) String name,
        @Size(max = 20) String goal,
        @Min(1) @Max(104) Integer weeks,
        LocalDate startDate,
        LocalDate endDate,
        @Size(max = 500) String description,
        @jakarta.validation.Valid List<PlanDayRequest> days
) {
}
