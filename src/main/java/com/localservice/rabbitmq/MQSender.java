package com.localservice.rabbitmq;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.localservice.config.RabbitMQTopicConfig;
import com.localservice.entity.VoucherOrder;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

@Service
public class MQSender {
    private final RabbitTemplate rabbit;
    private final ObjectMapper json;

    public MQSender(RabbitTemplate rabbit, ObjectMapper json) {
        this.rabbit = rabbit;
        this.json = json;
    }

    public CorrelationData sendSeckillMessage(VoucherOrder order) throws JsonProcessingException {
        String message = json.writeValueAsString(order);
        CorrelationData correlation = new CorrelationData(order.getId().toString());
        rabbit.convertAndSend(RabbitMQTopicConfig.EXCHANGE, "seckill.message", message, correlation);
        return correlation;
    }
}
