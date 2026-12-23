package com.fitness.workout.dto;

import java.util.List;

public record PlanDayTargetsVO(String title, List<PlanTargetVO> exercises) {
}
