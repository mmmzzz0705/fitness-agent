package com.fitness.exercise.dto;

import jakarta.validation.constraints.NotBlank;

public record ExerciseRequest(
        @NotBlank String name,
        @NotBlank String primaryMuscle,
        String secondaryMuscles,
        String bodyPart,
        String subMuscle,
        String equipment,
        String category,
        Integer difficulty,
        String instructions,
        String tips,
        String imageUrl,
        String videoUrl
) {
}
