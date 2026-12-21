package com.hmdp.rebbitmq;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hmdp.config.RabbitMQTopicConfig;
import com.hmdp.entity.VoucherOrder;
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

    public CorrelationData sendSeckillMessage(VoucherOrder order) {
        CorrelationData correlation = new CorrelationData(order.getId().toString());
        try {
            rabbit.convertAndSend(RabbitMQTopicConfig.EXCHANGE, "seckill.message",
                    json.writeValueAsString(order), correlation);
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException("Unable to serialize voucher order", ex);
        }
        return correlation;
    }
}
