package com.fitness.mall.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("mall_stock_flow")
public class MallStockFlow {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long skuId;
    private Long itemId;
    private String bizType;
    private String bizNo;
    private Integer changeQty;
    private LocalDateTime createdAt;
}
