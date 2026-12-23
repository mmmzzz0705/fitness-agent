package com.fitness.diet.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;

public record AddDietRequest(
        LocalDate recordDate,
        @NotBlank String mealType,
        Long foodId,
        String foodName,
        @NotNull BigDecimal amount,
        BigDecimal calories,
        BigDecimal proteinG,
        BigDecimal carbsG,
        BigDecimal fatG
) {
}
