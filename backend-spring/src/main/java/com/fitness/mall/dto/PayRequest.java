package com.fitness.mall.dto;

import jakarta.validation.constraints.NotBlank;

public record PayRequest(@NotBlank String channel) {
}
