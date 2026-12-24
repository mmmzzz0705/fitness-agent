package com.fitness.mall.mq;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitness.mall.entity.MallOutbox;
import com.fitness.mall.mapper.MallOutboxMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Outbox 定时投递：发布消息并等待 publisher confirm，ack 标记 SENT，失败指数退避重试，10 次后置 FAILED。
 */
@Component
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);
    private static final int MAX_RETRY = 10;

    private final MallOutboxMapper outboxMapper;
    private final RabbitTemplate rabbitTemplate;
    private final ObjectMapper objectMapper;

    public OutboxPublisher(MallOutboxMapper outboxMapper, RabbitTemplate rabbitTemplate, ObjectMapper objectMapper) {
        this.outboxMapper = outboxMapper;
        this.rabbitTemplate = rabbitTemplate;
        this.objectMapper = objectMapper;
    }

    @Scheduled(fixedDelay = 500, initialDelay = 2000)
    public void publishPending() {
        List<MallOutbox> list = outboxMapper.selectList(new LambdaQueryWrapper<MallOutbox>()
                .eq(MallOutbox::getStatus, "PENDING")
                .le(MallOutbox::getNextRetryAt, LocalDateTime.now())
                .orderByAsc(MallOutbox::getId)
                .last("LIMIT 50"));
        for (MallOutbox outbox : list) {
            publishOne(outbox);
        }
    }

    private void publishOne(MallOutbox outbox) {
        try {
            MallEvent event = objectMapper.readValue(outbox.getPayload(), MallEvent.class);
            CorrelationData correlationData = new CorrelationData(outbox.getEventId());
            rabbitTemplate.convertAndSend(outbox.getExchange(), outbox.getRoutingKey(), event, correlationData);
            CorrelationData.Confirm confirm = correlationData.getFuture().get(3, TimeUnit.SECONDS);
            if (confirm.isAck()) {
                outboxMapper.update(null, new LambdaUpdateWrapper<MallOutbox>()
                        .eq(MallOutbox::getId, outbox.getId())
                        .eq(MallOutbox::getStatus, "PENDING")
                        .set(MallOutbox::getStatus, "SENT"));
            } else {
                markRetry(outbox, "broker nack: " + confirm.getReason());
            }
        } catch (Exception e) {
            markRetry(outbox, e.getMessage());
        }
    }

    private void markRetry(MallOutbox outbox, String reason) {
        int retry = (outbox.getRetryCount() == null ? 0 : outbox.getRetryCount()) + 1;
        LambdaUpdateWrapper<MallOutbox> uw = new LambdaUpdateWrapper<MallOutbox>()
                .eq(MallOutbox::getId, outbox.getId())
                .eq(MallOutbox::getStatus, "PENDING");
        if (retry >= MAX_RETRY) {
            uw.set(MallOutbox::getStatus, "FAILED").set(MallOutbox::getRetryCount, retry);
            log.error("outbox publish failed permanently: eventId={} routingKey={} reason={}",
                    outbox.getEventId(), outbox.getRoutingKey(), reason);
        } else {
            long delaySec = Math.min(60L, 1L << Math.min(retry, 6));
            uw.set(MallOutbox::getRetryCount, retry)
                    .set(MallOutbox::getNextRetryAt, LocalDateTime.now().plusSeconds(delaySec));
            log.warn("outbox publish retry {}: eventId={} routingKey={} reason={}",
                    retry, outbox.getEventId(), outbox.getRoutingKey(), reason);
        }
        outboxMapper.update(null, uw);
    }
}
