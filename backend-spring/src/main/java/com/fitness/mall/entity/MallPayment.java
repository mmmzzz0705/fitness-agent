package com.fitness.mall.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("mall_payment")
public class MallPayment {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String payNo;
    private Long orderId;
    private String orderNo;
    private Long userId;
    private String channel;
    private BigDecimal amount;
    private String status;
    private String transactionId;
    private String codeUrl;
    private LocalDateTime paidAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
