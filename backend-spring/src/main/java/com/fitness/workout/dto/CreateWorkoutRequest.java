package com.fitness.workout.dto;

import jakarta.validation.constraints.Size;

public record CreateWorkoutRequest(@Size(max = 100) String name) {
}
