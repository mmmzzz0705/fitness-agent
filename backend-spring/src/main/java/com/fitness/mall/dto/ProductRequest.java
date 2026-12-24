package com.fitness.mall.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record ProductRequest(
        @NotNull Long categoryId,
        @NotBlank @Size(max = 120) String name,
        @Size(max = 200) String subtitle,
        String description,
        @Size(max = 500) String coverUrl,
        String images,
        @NotBlank String productType,
        String virtualType,
        @Min(1) Integer membershipDays,
        Integer status,
        @NotEmpty @Valid List<SkuRequest> skus) {
}
