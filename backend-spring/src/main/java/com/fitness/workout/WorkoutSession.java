package com.fitness.workout;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("workout_session")
public class WorkoutSession {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String name;
    private Long planDayId;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
    private Integer durationMin;
    private String notes;
    private BigDecimal totalVolume;
    private String status;
    private LocalDateTime createdAt;
}
