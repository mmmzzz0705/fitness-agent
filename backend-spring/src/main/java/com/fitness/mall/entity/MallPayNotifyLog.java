package com.fitness.mall.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("mall_pay_notify_log")
public class MallPayNotifyLog {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String channel;
    private String payNo;
    private String orderNo;
    private String rawBody;
    private Integer signatureValid;
    private Integer processed;
    private String errorMsg;
    private LocalDateTime createdAt;
}
