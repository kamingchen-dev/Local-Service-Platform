package com.localservice.rabbitmq;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.localservice.config.RabbitMQTopicConfig;
import com.localservice.entity.VoucherOrder;
import com.localservice.service.SeckillOrderProcessor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class MQReceiver {
    private final SeckillOrderProcessor orders;
    private final ObjectMapper json;

    public MQReceiver(SeckillOrderProcessor orders, ObjectMapper json) {
        this.orders = orders;
        this.json = json;
    }

    @RabbitListener(queues = RabbitMQTopicConfig.QUEUE)
    public void receiveSeckillMessage(String message) throws JsonProcessingException {
        VoucherOrder order = readOrder(message);
        if (orders.persist(order)) {
            log.info("Persisted flash-sale order {}", order.getId());
        }
    }

    @RabbitListener(queues = RabbitMQTopicConfig.SECKILL_FAILURE_QUEUE)
    public void recoverSeckillOrder(String message) {
        VoucherOrder order;
        try {
            order = readOrder(message);
        } catch (JsonProcessingException | IllegalArgumentException ex) {
            log.error("Discarded invalid flash-sale message from recovery queue", ex);
            return;
        }
        if (orders.rejectIfUnstored(order)) {
            log.info("Released failed flash-sale order {}", order.getId());
        }
    }

    private VoucherOrder readOrder(String message) throws JsonProcessingException {
        VoucherOrder order = json.readValue(message, VoucherOrder.class);
        if (order == null || order.getId() == null || order.getUserId() == null || order.getVoucherId() == null) {
            throw new IllegalArgumentException("Flash-sale message is missing order fields");
        }
        return order;
    }
}
