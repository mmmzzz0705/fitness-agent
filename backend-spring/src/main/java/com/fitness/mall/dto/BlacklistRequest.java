package com.fitness.mall.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record BlacklistRequest(
        @NotBlank String type,
        @NotBlank @Size(max = 100) String value) {
}
