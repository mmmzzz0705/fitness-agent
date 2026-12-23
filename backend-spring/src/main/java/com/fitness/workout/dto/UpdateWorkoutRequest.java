package com.fitness.workout.dto;

import jakarta.validation.constraints.Size;

public record UpdateWorkoutRequest(@Size(max = 100) String name, @Size(max = 500) String notes) {
}
