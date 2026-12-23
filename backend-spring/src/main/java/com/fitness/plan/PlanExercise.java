package com.fitness.plan;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

@Data
@TableName("plan_exercise")
public class PlanExercise {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long planDayId;
    private Long exerciseId;
    private Integer sortOrder;
    private Integer targetSets;
    private String targetReps;
    private BigDecimal targetWeight;
    private Integer restSec;
    private String notes;
}
