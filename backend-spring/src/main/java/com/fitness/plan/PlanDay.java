package com.fitness.plan;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("plan_day")
public class PlanDay {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long planId;
    private Integer dayIndex;
    private Integer dayOfWeek;
    private String title;
    private Integer isRest;
    private String notes;
}
