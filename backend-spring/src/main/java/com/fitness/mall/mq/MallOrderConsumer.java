package com.fitness.mall.mq;

import com.fitness.mall.service.EntitlementService;
import com.fitness.mall.service.OrderService;
import com.rabbitmq.client.Channel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Map;

/**
 * 商城 MQ 消费者：手动 ACK；处理异常时上抛由容器重试（3 次）后拒绝进死信队列。
 */
@Component
public class MallOrderConsumer {

    private static final Logger log = LoggerFactory.getLogger(MallOrderConsumer.class);

    private final EntitlementService entitlementService;
    private final OrderService orderService;

    public MallOrderConsumer(EntitlementService entitlementService, OrderService orderService) {
        this.entitlementService = entitlementService;
        this.orderService = orderService;
    }

    /** 支付成功 -> 虚拟子单发放权益（幂等） */
    @RabbitListener(queues = MallMqConstants.QUEUE_ORDER_PAID)
    public void onOrderPaid(MallEvent event, Channel channel,
                            @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag) throws IOException {
        String orderNo = payloadString(event, "orderNo");
        log.info("consume ORDER_PAID eventId={} orderNo={}", event.eventId(), orderNo);
        entitlementService.grantForOrder(orderNo);
        channel.basicAck(deliveryTag, false);
    }

    /** 延迟关单（5 分钟 / 30 分钟队列死信转入） */
    @RabbitListener(queues = MallMqConstants.QUEUE_ORDER_CLOSE)
    public void onOrderClose(MallEvent event, Channel channel,
                             @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag) throws IOException {
        String orderNo = payloadString(event, "orderNo");
        log.info("consume ORDER_CLOSE eventId={} orderNo={}", event.eventId(), orderNo);
        orderService.closeIfUnpaid(orderNo);
        channel.basicAck(deliveryTag, false);
    }

    /** 死信队列：只记录日志，保留消息供人工排查/重放 */
    @RabbitListener(queues = MallMqConstants.DLX_QUEUE)
    public void onDeadLetter(Message message, Channel channel,
                             @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag) throws IOException {
        log.error("mall dead letter received: {}", new String(message.getBody(), java.nio.charset.StandardCharsets.UTF_8));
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
}
