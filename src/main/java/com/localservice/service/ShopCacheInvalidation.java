package com.localservice.service;

import com.localservice.config.RabbitMQTopicConfig;
import com.localservice.utils.CacheClient;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.Arrays;

import static com.localservice.utils.RedisConstants.CACHE_SHOP_KEY;
import static com.localservice.utils.RedisConstants.LOCK_SHOP_KEY;
import static com.localservice.utils.RedisConstants.SHOP_GEO_KEY;

@Slf4j
@Service
public class ShopCacheInvalidation {
    private final CacheClient cache;
    private final StringRedisTemplate redis;
    private final RabbitTemplate rabbit;

    public ShopCacheInvalidation(CacheClient cache, StringRedisTemplate redis, RabbitTemplate rabbit) {
        this.cache = cache;
        this.redis = redis;
        this.rabbit = rabbit;
    }

    @TransactionalEventListener
    public void afterShopCommit(ShopChanged event) {
        String message = event.getId() + ":" + event.getOldType() + ":" + event.getNewType();
        try {
            invalidate(message);
        } catch (RuntimeException ex) {
            log.warn("Shop {} cache invalidation deferred to RabbitMQ ({})", event.getId(), ex.getClass().getSimpleName());
            try {
                rabbit.convertAndSend(RabbitMQTopicConfig.CACHE_QUEUE, message);
            } catch (AmqpException publishFailure) {
                log.error("Could not enqueue invalidation for shop {}. Cache TTL still applies.",
                        event.getId(), publishFailure);
            }
        }
    }

    @RabbitListener(queues = RabbitMQTopicConfig.CACHE_QUEUE)
    public void retry(String message) {
        invalidate(message);
        log.info("Completed queued shop cache invalidation for {}", message.split(":")[0]);
    }

    private void invalidate(String message) {
        String[] fields = message.split(":");
        long id = Long.parseLong(fields[0]);
        long oldType = Long.parseLong(fields[1]);
        long newType = Long.parseLong(fields[2]);
        cache.withTimedLock(LOCK_SHOP_KEY + id, () -> redis.delete(Arrays.asList(
                CACHE_SHOP_KEY + id, SHOP_GEO_KEY + oldType, SHOP_GEO_KEY + newType)));
    }

    @Value
    public static class ShopChanged {
        long id;
        long oldType;
        long newType;
    }
}
