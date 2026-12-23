package com.fitness.diet.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record AddDietRequest(
        LocalDate recordDate,
        @NotBlank
        @Pattern(regexp = "^(BREAKFAST|LUNCH|DINNER|SNACK)$", message = "餐次不合法")
        String mealType,
        Long foodId,
        @Size(max = 100) String foodName,
        @NotNull @DecimalMin("0.01") @DecimalMax("1000") BigDecimal amount,
        @DecimalMin("0") @DecimalMax("100000") BigDecimal calories,
        @DecimalMin("0") @DecimalMax("5000") BigDecimal proteinG,
        @DecimalMin("0") @DecimalMax("5000") BigDecimal carbsG,
        @DecimalMin("0") @DecimalMax("5000") BigDecimal fatG
) {
}
