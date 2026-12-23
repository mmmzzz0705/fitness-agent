package com.fitness.plan;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("training_plan")
public class TrainingPlan {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String name;
    private String goal;
    private LocalDate startDate;
    private LocalDate endDate;
    private Integer weeks;
    private String status;
    private Integer createdByAgent;
    private String description;
    private LocalDateTime createdAt;
}
