package com.localservice.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitMQTopicConfig {
    public static final String QUEUE = "seckillQueue";
    public static final String EXCHANGE = "seckillExchange";
    public static final String SECKILL_FAILURE_QUEUE = "seckill.orders.failed";
    public static final String CACHE_QUEUE = "shop.cache.invalidate";
    public static final String CACHE_DEAD_QUEUE = "shop.cache.invalidate.failed";

    @Bean
    public Queue queue() {
        return new Queue(QUEUE);
    }

    @Bean
    public TopicExchange topicExchange() {
        return new TopicExchange(EXCHANGE);
    }

    @Bean
    public Binding binding() {
        return BindingBuilder.bind(queue()).to(topicExchange()).with("seckill.#");
    }

    @Bean
    public Queue seckillFailureQueue() {
        return QueueBuilder.durable(SECKILL_FAILURE_QUEUE).build();
    }

    @Bean
    public Queue shopCacheQueue() {
        return QueueBuilder.durable(CACHE_QUEUE).withArgument("x-dead-letter-exchange", "")
                .withArgument("x-dead-letter-routing-key", CACHE_DEAD_QUEUE).build();
    }

    @Bean
    public Queue shopCacheFailedQueue() {
        return new Queue(CACHE_DEAD_QUEUE);
    }
}
