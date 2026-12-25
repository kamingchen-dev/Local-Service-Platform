package com.localservice.utils;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.redisson.client.RedisException;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import javax.annotation.PreDestroy;
import java.time.LocalDateTime;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Supplier;

import static com.localservice.utils.RedisConstants.CACHE_NULL_TTL;
import static com.localservice.utils.RedisConstants.CACHE_SHOP_TTL;

@Slf4j
@Component
public class CacheClient {
    private final StringRedisTemplate redis;
    private final RedissonClient redisson;
    private final ExecutorService rebuilds = new ThreadPoolExecutor(2, 2, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(32), new ThreadPoolExecutor.DiscardPolicy());

    public CacheClient(StringRedisTemplate redis, RedissonClient redisson) {
        this.redis = redis;
        this.redisson = redisson;
    }

    public void set(String key, Object value, Long time, TimeUnit unit) {
        redis.opsForValue().set(key, JSONUtil.toJsonStr(value), time, unit);
    }

    public void setWithLogicalExpire(String key, Object value, Long time, TimeUnit unit) {
        if (value == null) {
            redis.opsForValue().set(key, "", CACHE_NULL_TTL, TimeUnit.MINUTES);
            return;
        }
        RedisData entry = new RedisData();
        entry.setData(value);
        entry.setExpireTime(LocalDateTime.now().plusSeconds(unit.toSeconds(time)));
        long ttl = Math.max(TimeUnit.MINUTES.toSeconds(CACHE_SHOP_TTL), unit.toSeconds(time) + 60);
        set(key, entry, ttl, TimeUnit.SECONDS);
    }

    public <R, ID> R queryWithPassThrough(String prefix, ID id, Class<R> type, Function<ID, R> fetch,
                                         Long time, TimeUnit unit) {
        String key = prefix + id;
        String json = redis.opsForValue().get(key);
        if (json != null) {
            return json.isEmpty() ? null : JSONUtil.toBean(json, type);
        }
        R value = fetch.apply(id);
        if (value == null) {
            redis.opsForValue().set(key, "", CACHE_NULL_TTL, TimeUnit.MINUTES);
        } else {
            set(key, value, time, unit);
        }
        return value;
    }

    public <R, ID> R queryWithLogicalExpire(String prefix, ID id, Class<R> type, Function<ID, R> fetch,
                                           Long time, TimeUnit unit, String lockPrefix) {
        String key = prefix + id;
        String lockKey = lockPrefix + id;
        try {
            String json = redis.opsForValue().get(key);
            if (json == null) {
                return withLock(lockKey, () -> {
                    String current = redis.opsForValue().get(key);
                    if (current != null) {
                        return decode(current, type);
                    }
                    R value = fetch.apply(id);
                    setWithLogicalExpire(key, value, time, unit);
                    return value;
                });
            }
            if (!json.isEmpty() && isStale(json)) {
                rebuilds.execute(() -> refresh(key, lockKey, () -> fetch.apply(id), time, unit));
            }
            return decode(json, type);
        } catch (DataAccessException | RedisException ex) {
            log.debug("Using the database while the cache is unavailable", ex);
            return fetch.apply(id);
        }
    }

    private void refresh(String key, String lockKey, Supplier<?> fetch, long time, TimeUnit unit) {
        RLock lock = redisson.getLock(lockKey);
        try {
            if (!lock.tryLock()) {
                return;
            }
            try {
                String current = redis.opsForValue().get(key);
                if (current != null && !current.isEmpty() && isStale(current)) {
                    setWithLogicalExpire(key, fetch.get(), time, unit);
                }
            } finally {
                lock.unlock();
            }
        } catch (RuntimeException ex) {
            log.warn("Cache refresh failed for {}", key, ex);
        }
    }

    public <T> T withLock(String lockKey, Supplier<T> work) {
        RLock lock = redisson.getLock(lockKey);
        lock.lock();
        try {
            return work.get();
        } finally {
            lock.unlock();
        }
    }

    public <T> T withTimedLock(String lockKey, Supplier<T> work) {
        RLock lock = redisson.getLock(lockKey);
        try {
            if (!lock.tryLock(1, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Cache entry is currently being rebuilt");
            }
            try {
                return work.get();
            } finally {
                lock.unlock();
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Cache invalidation was interrupted", ex);
        }
    }

    private boolean isStale(String json) {
        LocalDateTime expiry = JSONUtil.toBean(json, RedisData.class).getExpireTime();
        return expiry == null || !expiry.isAfter(LocalDateTime.now());
    }

    private <R> R decode(String json, Class<R> type) {
        if (json.isEmpty()) {
            return null;
        }
        JSONObject object = JSONUtil.parseObj(json);
        Object data = object.get("data");
        // Existing entries written by the original cache-aside path contained the domain object directly.
        return data instanceof JSONObject ? JSONUtil.toBean((JSONObject) data, type) : JSONUtil.toBean(object, type);
    }

    @PreDestroy
    public void stopRebuilds() {
        rebuilds.shutdownNow();
    }
}
