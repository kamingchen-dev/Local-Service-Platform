package com.localservice;

import com.localservice.config.RabbitMQTopicConfig;
import com.localservice.rabbitmq.OrderRetryRecovery;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.ImmediateRequeueAmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.support.ListenerExecutionFailedException;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class OrderRetryRecoveryTest {
    private final RabbitTemplate rabbit = mock(RabbitTemplate.class);
    private final OrderRetryRecovery recovery = new OrderRetryRecovery(rabbit);
    private final RuntimeException failure = new RuntimeException("Temporary storage failure");

    @Test
    void acceptsRecoveryOnlyAfterPublishingTheOriginalBodyAsPersistent() {
        Message original = delivery(RabbitMQTopicConfig.QUEUE);
        doAnswer(invocation -> {
            Message outgoing = invocation.getArgument(2);
            assertArrayEquals(original.getBody(), outgoing.getBody());
            assertEquals(MessageDeliveryMode.PERSISTENT, outgoing.getMessageProperties().getDeliveryMode());
            CorrelationData correlation = invocation.getArgument(3);
            correlation.getFuture().set(new CorrelationData.Confirm(true, null));
            return null;
        }).when(rabbit).send(eq(""), eq(RabbitMQTopicConfig.SECKILL_FAILURE_QUEUE), any(), any());

        recovery.recover(original, failure);
    }

    @Test
    void requeuesWhenTheBrokerReturnsAnUnroutableRecoveryMessage() {
        Message original = delivery(RabbitMQTopicConfig.QUEUE);
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(3);
            correlation.setReturnedMessage(invocation.getArgument(2));
            correlation.getFuture().set(new CorrelationData.Confirm(true, null));
            return null;
        }).when(rabbit).send(eq(""), eq(RabbitMQTopicConfig.SECKILL_FAILURE_QUEUE), any(), any());

        assertThrows(ImmediateRequeueAmqpException.class, () -> recovery.recover(original, failure));
    }

    @Test
    void retainsFailedCompensationAndPreservesCacheDeadLetterHandling() {
        assertThrows(ImmediateRequeueAmqpException.class,
                () -> recovery.recover(delivery(RabbitMQTopicConfig.SECKILL_FAILURE_QUEUE), failure));
        ListenerExecutionFailedException rejected = assertThrows(ListenerExecutionFailedException.class,
                () -> recovery.recover(delivery(RabbitMQTopicConfig.CACHE_QUEUE), failure));
        assertTrue(rejected.getCause() instanceof AmqpRejectAndDontRequeueException);
        verifyNoInteractions(rabbit);
    }

    private Message delivery(String queue) {
        MessageProperties properties = new MessageProperties();
        properties.setConsumerQueue(queue);
        return new Message("{\"id\":123,\"userId\":8,\"voucherId\":9}".getBytes(StandardCharsets.UTF_8), properties);
    }
}
