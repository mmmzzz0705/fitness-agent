package com.fitness.exercise.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ExerciseRequest(
        @NotBlank @Size(max = 100) String name,
        @NotBlank @Size(max = 50) String primaryMuscle,
        @Size(max = 255) String secondaryMuscles,
        @Size(max = 30) String bodyPart,
        @Size(max = 30) String subMuscle,
        @Size(max = 50) String equipment,
        @Size(max = 30) String category,
        @Min(1) @Max(5) Integer difficulty,
        @Size(max = 5000) String instructions,
        @Size(max = 5000) String tips,
        @Size(max = 255) @Pattern(regexp = "^(|https?://.+)$", message = "图片地址必须为 http/https") String imageUrl,
        @Size(max = 255) @Pattern(regexp = "^(|https?://.+)$", message = "视频地址必须为 http/https") String videoUrl
) {
}
