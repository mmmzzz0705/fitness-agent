package com.fitness.mall.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("mall_seckill_record")
public class MallSeckillRecord {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long sessionId;
    private Long itemId;
    private Long userId;
    private String requestId;
    private String orderNo;
    private Integer quantity;
    private String status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
