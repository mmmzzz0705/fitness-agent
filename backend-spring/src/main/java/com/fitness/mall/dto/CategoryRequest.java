package com.fitness.mall.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CategoryRequest(
        @NotBlank @Size(max = 50) String name,
        @Size(max = 100) String icon,
        Integer sortOrder,
        Integer status) {
}
