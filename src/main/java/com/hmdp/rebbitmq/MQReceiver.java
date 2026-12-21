package com.hmdp.rebbitmq;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hmdp.config.RabbitMQTopicConfig;
import com.hmdp.entity.VoucherOrder;
import com.hmdp.service.ISeckillVoucherService;
import com.hmdp.service.IVoucherOrderService;
import com.hmdp.service.OrderReservations;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
public class MQReceiver {
    private final IVoucherOrderService orders;
    private final ISeckillVoucherService stock;
    private final OrderReservations reservations;
    private final ObjectMapper json;

    public MQReceiver(IVoucherOrderService orders, ISeckillVoucherService stock,
                      OrderReservations reservations, ObjectMapper json) {
        this.orders = orders;
        this.stock = stock;
        this.reservations = reservations;
        this.json = json;
    }

    @Transactional
    @RabbitListener(queues = RabbitMQTopicConfig.QUEUE)
    public void receiveSeckillMessage(String message) throws JsonProcessingException {
        VoucherOrder order = json.readValue(message, VoucherOrder.class);
        if (orders.getById(order.getId()) != null) {
            return;
        }
        long previouslyOrdered = orders.query().eq("user_id", order.getUserId())
                .eq("voucher_id", order.getVoucherId()).count();
        if (previouslyOrdered > 0) {
            reservations.reject(order);
            return;
        }
        boolean available = stock.update().setSql("stock = stock - 1")
                .eq("voucher_id", order.getVoucherId()).gt("stock", 0).update();
        if (!available) {
            reservations.reject(order);
            return;
        }
        if (!orders.save(order)) {
            throw new IllegalStateException("Voucher order could not be stored");
        }
        log.info("Persisted flash-sale order {}", order.getId());
    }
}
