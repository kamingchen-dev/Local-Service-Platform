package com.hmdp.rebbitmq;

import com.alibaba.fastjson.JSON;
import com.hmdp.config.RabbitMQTopicConfig;
import com.hmdp.entity.VoucherOrder;
import com.hmdp.service.ISeckillVoucherService;
import com.hmdp.service.IVoucherOrderService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.Resource;

@Slf4j
@Service
public class MQReceiver {

    @Resource
    IVoucherOrderService voucherOrderService;

    @Resource
    ISeckillVoucherService seckillVoucherService;

    // The transaction keeps the database stock decrement and order insert together.
    @Transactional
    @RabbitListener(queues = RabbitMQTopicConfig.QUEUE)
    public void receiveSeckillMessage(String msg){
        log.debug("Received seckill order message, payload={}", msg);
        VoucherOrder voucherOrder = JSON.parseObject(msg, VoucherOrder.class);

        Long voucherId = voucherOrder.getVoucherId();
        Long userId = voucherOrder.getUserId();
        int count = voucherOrderService.query().eq("user_id",userId).eq("voucher_id", voucherId).count();
        if(count>0){
            log.warn("Duplicate voucher order detected, userId={}, voucherId={}, orderId={}",
                    userId, voucherId, voucherOrder.getId());
            return ;
        }
        boolean success = seckillVoucherService
                .update()
                .setSql("stock = stock-1")
                .eq("voucher_id", voucherId)
                .gt("stock",0) // Prevent overselling with a conditional stock update.
                .update();
        if(!success){
            log.warn("Voucher stock unavailable during order persistence, userId={}, voucherId={}, orderId={}",
                    userId, voucherId, voucherOrder.getId());
            return;
        }
        voucherOrderService.save(voucherOrder);
        log.info("Seckill voucher order persisted, userId={}, voucherId={}, orderId={}",
                userId, voucherId, voucherOrder.getId());
    }

}
