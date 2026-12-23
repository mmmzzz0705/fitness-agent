package com.fitness.profile.dto;

import java.math.BigDecimal;

public record ProfileRequest(
        String goal,
        String gender,
        Integer birthYear,
        BigDecimal heightCm,
        BigDecimal weightKg,
        String experienceLevel,
        Integer weeklyFrequency,
        String equipment,
        String injuries,
        String preferences,
        Integer dailyCalories,
        Integer proteinG,
        Integer carbsG,
        Integer fatG
) {
}
