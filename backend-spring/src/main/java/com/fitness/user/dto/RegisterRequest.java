package com.fitness.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank
        @Pattern(regexp = "^[a-zA-Z0-9_]{3,20}$", message = "用户名需为 3-20 位字母、数字或下划线")
        String username,
        @NotBlank
        @Size(min = 8, max = 50, message = "密码长度需为 8-50 位")
        @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).+$", message = "密码至少 8 位且需同时包含字母和数字")
        String password,
        @NotBlank
        @Size(max = 50, message = "昵称最长 50 字")
        String nickname
) {
}
