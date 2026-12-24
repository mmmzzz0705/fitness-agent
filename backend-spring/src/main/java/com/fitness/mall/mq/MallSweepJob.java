package com.fitness.mall.mq;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fitness.mall.entity.MallOrder;
import com.fitness.mall.enums.OrderStatus;
import com.fitness.mall.mapper.MallOrderMapper;
import com.fitness.mall.service.OrderService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 定时兜底：延迟消息丢失时关闭超时未支付订单（closeIfUnpaid 幂等）。
 */
@Component
public class MallSweepJob {

    private static final Logger log = LoggerFactory.getLogger(MallSweepJob.class);

    private final MallOrderMapper orderMapper;
    private final OrderService orderService;

    public MallSweepJob(MallOrderMapper orderMapper, OrderService orderService) {
        this.orderMapper = orderMapper;
        this.orderService = orderService;
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 30_000)
    public void closeExpiredOrders() {
        List<MallOrder> expired = orderMapper.selectList(new LambdaQueryWrapper<MallOrder>()
                .eq(MallOrder::getStatus, OrderStatus.WAIT_PAY.name())
                .lt(MallOrder::getExpireTime, LocalDateTime.now())
                .orderByAsc(MallOrder::getId)
                .last("LIMIT 200"));
        for (MallOrder order : expired) {
            try {
                orderService.closeIfUnpaid(order.getOrderNo());
            } catch (Exception e) {
                log.error("sweep close order failed: orderNo={}", order.getOrderNo(), e);
            }
        }
    }
}
