package com.localservice.rabbitmq;

import com.localservice.config.RabbitMQTopicConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.ImmediateRequeueAmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.amqp.rabbit.retry.RejectAndDontRequeueRecoverer;
import org.springframework.stereotype.Component;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Slf4j
@Component
public class OrderRetryRecovery implements MessageRecoverer {
    private final RabbitTemplate rabbit;
    private final MessageRecoverer reject = new RejectAndDontRequeueRecoverer();

    public OrderRetryRecovery(RabbitTemplate rabbit) {
        this.rabbit = rabbit;
    }

    @Override
    public void recover(Message message, Throwable cause) {
        String queue = message.getMessageProperties().getConsumerQueue();
        if (RabbitMQTopicConfig.SECKILL_FAILURE_QUEUE.equals(queue)) {
            log.warn("Flash-sale recovery is unavailable after retries; requeuing", cause);
            throw new ImmediateRequeueAmqpException("Flash-sale recovery is unavailable", cause);
        }
        if (!RabbitMQTopicConfig.QUEUE.equals(queue)) {
            reject.recover(message, cause);
            return;
        }

        MessageProperties properties = new MessageProperties();
        properties.setContentType(message.getMessageProperties().getContentType());
        properties.setContentEncoding(message.getMessageProperties().getContentEncoding());
        properties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
        CorrelationData correlation = new CorrelationData();
        CorrelationData.Confirm confirm;
        try {
            rabbit.send("", RabbitMQTopicConfig.SECKILL_FAILURE_QUEUE,
                    new Message(message.getBody(), properties), correlation);
            confirm = correlation.getFuture().get(5, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ImmediateRequeueAmqpException("Interrupted while confirming flash-sale recovery", ex);
        } catch (ExecutionException | TimeoutException | AmqpException ex) {
            throw new ImmediateRequeueAmqpException("Unable to confirm flash-sale recovery", ex);
        }
        if (!confirm.isAck() || correlation.getReturnedMessage() != null) {
            throw new ImmediateRequeueAmqpException("Broker did not accept flash-sale recovery");
        }
        log.warn("Flash-sale order moved to recovery after consumer retries", cause);
    }
}
