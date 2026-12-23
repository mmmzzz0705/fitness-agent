package com.fitness.workout;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("workout_set")
public class WorkoutSet {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long sessionId;
    private Long exerciseId;
    private Integer setIndex;
    private BigDecimal weightKg;
    private Integer reps;
    private BigDecimal rpe;
    private Integer isWarmup;
    private Integer restSec;
    private Integer completed;
    private LocalDateTime createdAt;
}
