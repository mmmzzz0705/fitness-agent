package com.fitness.workout.dto;

import com.fitness.workout.WorkoutSession;

import java.util.List;

public record WorkoutDetailVO(WorkoutSession session, List<SetVO> sets, PlanDayTargetsVO planDay) {
}
