package com.fitness.plan.dto;

import com.fitness.plan.TrainingPlan;

import java.util.List;

public record PlanDetailVO(TrainingPlan plan, List<PlanDayVO> days) {
}
