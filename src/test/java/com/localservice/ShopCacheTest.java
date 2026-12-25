package com.localservice;

import com.localservice.config.RabbitMQTopicConfig;
import com.localservice.entity.Shop;
import com.localservice.service.ShopCacheInvalidation;
import com.localservice.utils.CacheClient;
import org.junit.jupiter.api.Test;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ShopCacheTest {
    @Test
    @SuppressWarnings("unchecked")
    void coldLookupReadsDatabaseAndWritesARealTtl() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        RedissonClient redisson = mock(RedissonClient.class);
        RLock lock = mock(RLock.class);
        when(redis.opsForValue()).thenReturn(values);
        when(redisson.getLock("lock:shop:7")).thenReturn(lock);
        CacheClient cache = new CacheClient(redis, redisson);
        try {
            Shop shop = new Shop().setId(7L).setName("Cold cache shop");
            assertSame(shop, cache.queryWithLogicalExpire("cache:shop:", 7L, Shop.class,
                    id -> shop, 60L, TimeUnit.SECONDS, "lock:shop:"));
            verify(values).set(eq("cache:shop:7"), contains("expireTime"), eq(1800L), eq(TimeUnit.SECONDS));
            verify(lock).unlock();
        } finally {
            cache.stopRebuilds();
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void missingShopGetsShortLivedNegativeCache() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        RedissonClient redisson = mock(RedissonClient.class);
        when(redis.opsForValue()).thenReturn(values);
        when(redisson.getLock(anyString())).thenReturn(mock(RLock.class));
        CacheClient cache = new CacheClient(redis, redisson);
        try {
            assertNull(cache.queryWithLogicalExpire("cache:shop:", 8L, Shop.class,
                    id -> null, 60L, TimeUnit.SECONDS, "lock:shop:"));
            verify(values).set("cache:shop:8", "", 2L, TimeUnit.MINUTES);
            when(values.get("cache:shop:8")).thenReturn("");
            assertNull(cache.queryWithLogicalExpire("cache:shop:", 8L, Shop.class,
                    id -> { throw new AssertionError("Negative-cache hits should not read the database"); },
                    60L, TimeUnit.SECONDS, "lock:shop:"));
        } finally {
            cache.stopRebuilds();
        }
    }

    @Test
    void failedInvalidationQueuesRetryAndReplayEvictsShopAndGeoEntries() {
        CacheClient cache = mock(CacheClient.class);
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        RabbitTemplate rabbit = mock(RabbitTemplate.class);
        when(cache.withTimedLock(eq("lock:shop:7"), any())).thenThrow(new RedisConnectionFailureException("temporary"))
                .thenAnswer(invocation -> ((Supplier<?>) invocation.getArgument(1)).get());
        ShopCacheInvalidation service = new ShopCacheInvalidation(cache, redis, rabbit);
        service.afterShopCommit(new ShopCacheInvalidation.ShopChanged(7L, 1L, 2L));
        verify(rabbit).convertAndSend(RabbitMQTopicConfig.CACHE_QUEUE, "7:1:2");
        service.retry("7:1:2");
        verify(redis).delete(Arrays.asList("cache:shop:7", "shop:geo:1", "shop:geo:2"));
    }
}
