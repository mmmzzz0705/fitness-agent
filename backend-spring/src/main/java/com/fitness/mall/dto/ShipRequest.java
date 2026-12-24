package com.fitness.mall.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ShipRequest(@NotBlank @Size(max = 64) String trackingNo) {
}
