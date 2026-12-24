package com.fitness.mall.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("mall_sub_order")
public class MallSubOrder {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String subOrderNo;
    private Long orderId;
    private String orderNo;
    private Long userId;
    private String subType;
    private String status;
    private BigDecimal amount;
    private BigDecimal freightAmount;
    private String trackingNo;
    private LocalDateTime shippedAt;
    private LocalDateTime receivedAt;
    private LocalDateTime fulfilledAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
