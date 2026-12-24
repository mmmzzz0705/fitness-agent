package com.fitness.mall.mq;

import com.fitness.mall.service.SeckillService;
import com.rabbitmq.client.Channel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Map;

/**
 * 秒杀异步建单消费者：消费 mall.order.create.queue，按预扣记录生成订单（幂等），
 * 失败由容器重试 3 次后进入死信队列，残留 RESERVED 由对账任务补偿。
 */
@Component
public class SeckillOrderConsumer {

    private static final Logger log = LoggerFactory.getLogger(SeckillOrderConsumer.class);

    private final SeckillService seckillService;

    public SeckillOrderConsumer(SeckillService seckillService) {
        this.seckillService = seckillService;
    }

    @RabbitListener(queues = MallMqConstants.QUEUE_ORDER_CREATE)
    public void onSeckillOrderCreate(MallEvent event, Channel channel,
                                     @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag) throws IOException {
        String requestId = payloadString(event, "requestId");
        Long addressId = payloadLong(event, "addressId");
        log.info("consume SECKILL_ORDER_CREATE eventId={} requestId={}", event.eventId(), requestId);
        seckillService.createOrderFromRecord(requestId, addressId);
        channel.basicAck(deliveryTag, false);
    }

    private static String payloadString(MallEvent event, String key) {
        if (event.payload() instanceof Map<?, ?> map) {
            Object value = map.get(key);
            if (value != null) {
                return String.valueOf(value);
            }
        }
        throw new IllegalArgumentException("missing payload key: " + key);
    }

    private static Long payloadLong(MallEvent event, String key) {
        if (event.payload() instanceof Map<?, ?> map) {
            Object value = map.get(key);
            if (value instanceof Number n) {
                return n.longValue();
            }
            if (value != null) {
                try {
                    return Long.parseLong(String.valueOf(value));
                } catch (NumberFormatException ignored) {
                    return null;
                }
            }
        }
        return null;
    }
}
