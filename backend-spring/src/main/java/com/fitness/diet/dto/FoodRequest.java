package com.fitness.diet.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record FoodRequest(
        @NotBlank @Size(max = 100) String name,
        @Size(max = 100) String brand,
        @Size(max = 30) String servingUnit,
        @DecimalMin("1") @DecimalMax("5000") BigDecimal servingSizeG,
        @NotNull @DecimalMin("0") @DecimalMax("10000") BigDecimal calories,
        @DecimalMin("0") @DecimalMax("1000") BigDecimal proteinG,
        @DecimalMin("0") @DecimalMax("1000") BigDecimal carbsG,
        @DecimalMin("0") @DecimalMax("1000") BigDecimal fatG
) {
}
