package com.fitness.profile.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record ProfileRequest(
        @Size(max = 20) String goal,
        @Size(max = 10) String gender,
        @Min(1900) @Max(2100) Integer birthYear,
        @DecimalMin("50") @DecimalMax("260") BigDecimal heightCm,
        @DecimalMin("20") @DecimalMax("500") BigDecimal weightKg,
        @Size(max = 20) String experienceLevel,
        @Min(0) @Max(14) Integer weeklyFrequency,
        @Size(max = 500) String equipment,
        @Size(max = 500) String injuries,
        @Size(max = 500) String preferences,
        @Min(500) @Max(10000) Integer dailyCalories,
        @Min(0) @Max(2000) Integer proteinG,
        @Min(0) @Max(2000) Integer carbsG,
        @Min(0) @Max(1000) Integer fatG
) {
}
