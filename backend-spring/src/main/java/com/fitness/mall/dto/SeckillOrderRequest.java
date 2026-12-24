package com.fitness.mall.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record SeckillOrderRequest(
        @NotNull @Min(1) @Max(99) Integer quantity,
        @NotBlank @Size(max = 40) String requestId,
        Long addressId,
        String captchaId,
        String captchaAnswer) {
}
