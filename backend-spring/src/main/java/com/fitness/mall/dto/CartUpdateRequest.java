package com.fitness.mall.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public record CartUpdateRequest(
        @Min(1) @Max(99) Integer quantity,
        Integer checked) {
}
