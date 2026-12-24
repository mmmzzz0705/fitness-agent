package com.fitness.mall.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("mall_product")
public class MallProduct {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long categoryId;
    private String name;
    private String subtitle;
    private String description;
    private String coverUrl;
    private String images;
    private String productType;
    private String virtualType;
    private Integer membershipDays;
    private Integer status;
    private Integer sales;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
