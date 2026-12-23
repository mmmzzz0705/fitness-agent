package com.fitness.exercise;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("exercise")
public class Exercise {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String name;
    private String nameEn;
    private String primaryMuscle;
    private String secondaryMuscles;
    private String bodyPart;
    private String subMuscle;
    private String equipment;
    private String category;
    private Integer difficulty;
    private String instructions;
    private String tips;
    private String imageUrl;
    private String videoUrl;
    private Integer isCustom;
    private Long createdBy;
    private LocalDateTime createdAt;
}
