package com.fitness.diet.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record FoodRequest(
        @NotBlank String name,
        String brand,
        String servingUnit,
        BigDecimal servingSizeG,
        @NotNull BigDecimal calories,
        BigDecimal proteinG,
        BigDecimal carbsG,
        BigDecimal fatG
) {
}
