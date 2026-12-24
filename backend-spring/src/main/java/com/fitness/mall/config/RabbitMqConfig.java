package com.fitness.mall.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitness.mall.mq.MallMqConstants;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 商城 RabbitMQ 拓扑：
 * mall.exchange(topic) 负责业务消息与延迟队列投递；mall.dlx.exchange 收集失败/重试耗尽的消息。
 */
@Configuration
public class RabbitMqConfig {

    private static final int DELAY_5M_MS = 5 * 60 * 1000;
    private static final int DELAY_30M_MS = 30 * 60 * 1000;

    @Bean
    public TopicExchange mallExchange() {
        return new TopicExchange(MallMqConstants.EXCHANGE, true, false);
    }

    @Bean
    public DirectExchange mallDlxExchange() {
        return new DirectExchange(MallMqConstants.DLX_EXCHANGE, true, false);
    }

    @Bean
    public Queue mallDlxQueue() {
        return QueueBuilder.durable(MallMqConstants.DLX_QUEUE).build();
    }

    @Bean
    public Queue mallOrderCreateQueue() {
        return QueueBuilder.durable(MallMqConstants.QUEUE_ORDER_CREATE)
                .deadLetterExchange(MallMqConstants.DLX_EXCHANGE)
                .deadLetterRoutingKey(MallMqConstants.DLX_ROUTING_KEY)
                .build();
    }

    @Bean
    public Queue mallOrderDelay5mQueue() {
        return QueueBuilder.durable(MallMqConstants.QUEUE_ORDER_DELAY_5M)
                .ttl(DELAY_5M_MS)
                .deadLetterExchange(MallMqConstants.EXCHANGE)
                .deadLetterRoutingKey(MallMqConstants.RK_ORDER_CLOSE)
                .build();
    }

    @Bean
    public Queue mallOrderDelay30mQueue() {
        return QueueBuilder.durable(MallMqConstants.QUEUE_ORDER_DELAY_30M)
                .ttl(DELAY_30M_MS)
                .deadLetterExchange(MallMqConstants.EXCHANGE)
                .deadLetterRoutingKey(MallMqConstants.RK_ORDER_CLOSE)
                .build();
    }

    @Bean
    public Queue mallOrderCloseQueue() {
        return QueueBuilder.durable(MallMqConstants.QUEUE_ORDER_CLOSE)
                .deadLetterExchange(MallMqConstants.DLX_EXCHANGE)
                .deadLetterRoutingKey(MallMqConstants.DLX_ROUTING_KEY)
                .build();
    }

    @Bean
    public Queue mallOrderPaidQueue() {
        return QueueBuilder.durable(MallMqConstants.QUEUE_ORDER_PAID)
                .deadLetterExchange(MallMqConstants.DLX_EXCHANGE)
                .deadLetterRoutingKey(MallMqConstants.DLX_ROUTING_KEY)
                .build();
    }

    @Bean
    public Binding bindDlxQueue(@Qualifier("mallDlxQueue") Queue queue,
                                @Qualifier("mallDlxExchange") DirectExchange exchange) {
        return BindingBuilder.bind(queue).to(exchange).with(MallMqConstants.DLX_ROUTING_KEY);
    }

    @Bean
    public Binding bindOrderCreate(@Qualifier("mallOrderCreateQueue") Queue queue,
                                   @Qualifier("mallExchange") TopicExchange exchange) {
        return BindingBuilder.bind(queue).to(exchange).with(MallMqConstants.RK_ORDER_CREATE);
    }

    @Bean
    public Binding bindOrderDelay5m(@Qualifier("mallOrderDelay5mQueue") Queue queue,
                                    @Qualifier("mallExchange") TopicExchange exchange) {
        return BindingBuilder.bind(queue).to(exchange).with(MallMqConstants.RK_ORDER_CLOSE_DELAY_5M);
    }

    @Bean
    public Binding bindOrderDelay30m(@Qualifier("mallOrderDelay30mQueue") Queue queue,
                                     @Qualifier("mallExchange") TopicExchange exchange) {
        return BindingBuilder.bind(queue).to(exchange).with(MallMqConstants.RK_ORDER_CLOSE_DELAY_30M);
    }

    @Bean
    public Binding bindOrderClose(@Qualifier("mallOrderCloseQueue") Queue queue,
                                  @Qualifier("mallExchange") TopicExchange exchange) {
        return BindingBuilder.bind(queue).to(exchange).with(MallMqConstants.RK_ORDER_CLOSE);
    }

    @Bean
    public Binding bindOrderPaid(@Qualifier("mallOrderPaidQueue") Queue queue,
                                 @Qualifier("mallExchange") TopicExchange exchange) {
        return BindingBuilder.bind(queue).to(exchange).with(MallMqConstants.RK_ORDER_PAID);
    }

    @Bean
    public MessageConverter jsonMessageConverter(ObjectMapper objectMapper) {
        return new Jackson2JsonMessageConverter(objectMapper);
    }
}
