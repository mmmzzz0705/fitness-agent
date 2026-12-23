package com.fitness.diet.dto;

import com.fitness.diet.DietRecord;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public record DietDayVO(
        LocalDate date,
        BigDecimal calories,
        BigDecimal proteinG,
        BigDecimal carbsG,
        BigDecimal fatG,
        Map<String, List<DietRecord>> meals
) {
}
