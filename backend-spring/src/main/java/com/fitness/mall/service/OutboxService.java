package com.fitness.mall.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitness.mall.entity.MallOutbox;
import com.fitness.mall.mapper.MallOutboxMapper;
import com.fitness.mall.mq.MallEvent;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * 本地消息表：在业务事务内写入待投递事件，由 {@code OutboxPublisher} 定时投递。
 */
@Service
public class OutboxService {

    private final MallOutboxMapper outboxMapper;
    private final ObjectMapper objectMapper;

    public OutboxService(MallOutboxMapper outboxMapper, ObjectMapper objectMapper) {
        this.outboxMapper = outboxMapper;
        this.objectMapper = objectMapper;
    }

    public void append(String exchange, String routingKey, MallEvent event) {
        MallOutbox o = new MallOutbox();
        o.setEventId(event.eventId());
        o.setExchange(exchange);
        o.setRoutingKey(routingKey);
        try {
            o.setPayload(objectMapper.writeValueAsString(event));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("serialize mall event failed", e);
        }
        o.setStatus("PENDING");
        o.setRetryCount(0);
        o.setNextRetryAt(LocalDateTime.now());
        outboxMapper.insert(o);
    }
}
