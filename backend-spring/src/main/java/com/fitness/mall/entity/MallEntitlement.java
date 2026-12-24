package com.fitness.mall.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("mall_entitlement")
public class MallEntitlement {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private Long productId;
    private Long skuId;
    private String orderNo;
    private String subOrderNo;
    private String entitlementType;
    private LocalDateTime expireAt;
    private String status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
