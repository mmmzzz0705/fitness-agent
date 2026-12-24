package com.fitness.mall.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;
import java.util.List;

public record SeckillSessionRequest(
        @NotBlank @Size(max = 80) String name,
        @NotNull LocalDateTime startTime,
        @NotNull LocalDateTime endTime,
        Integer status,
        @NotEmpty @Valid List<SeckillItemRequest> items) {
}
