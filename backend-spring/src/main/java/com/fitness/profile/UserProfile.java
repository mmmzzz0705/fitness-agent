package com.fitness.profile;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 用户画像：结构化长期记忆（精确查询：目标/水平/器械/伤病等） */
@Data
@TableName("user_profile")
public class UserProfile {
    @TableId(type = IdType.INPUT)
    private Long userId;
    private String goal;
    private String gender;
    private Integer birthYear;
    private BigDecimal heightCm;
    private BigDecimal weightKg;
    private String experienceLevel;
    private Integer weeklyFrequency;
    private String equipment;
    private String injuries;
    private String preferences;
    private Integer dailyCalories;
    private Integer proteinG;
    private Integer carbsG;
    private Integer fatG;
    private LocalDateTime updatedAt;
}
