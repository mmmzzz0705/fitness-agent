package com.fitness.mall.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RefundRejectRequest(@NotBlank @Size(max = 200) String reason) {
}
