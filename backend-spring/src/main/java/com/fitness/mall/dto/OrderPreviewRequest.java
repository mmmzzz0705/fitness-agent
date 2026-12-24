package com.fitness.mall.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

public record OrderPreviewRequest(
        @NotEmpty @Valid List<OrderItemRequest> items,
        Long couponId) {
}
