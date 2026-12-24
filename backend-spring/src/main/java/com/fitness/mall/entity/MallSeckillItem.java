package com.fitness.mall.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("mall_seckill_item")
public class MallSeckillItem {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long sessionId;
    private Long skuId;
    private Long productId;
    private BigDecimal seckillPrice;
    private Integer stock;
    private Integer sold;
    private Integer limitPerUser;
    private Integer sortOrder;
    private Integer status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
