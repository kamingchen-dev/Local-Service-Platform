package com.localservice.service;

import com.localservice.entity.VoucherOrder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import static com.localservice.utils.RedisConstants.SECKILL_STOCK_KEY;

@Service
public class OrderReservations {
    private static final String STATUS_PREFIX = "seckill:status:";
    private static final String PENDING_INDEX = "seckill:pending";
    private static final DefaultRedisScript<Long> RESERVE = script("seckill.lua");
    private static final DefaultRedisScript<Long> REJECT = script("reject-order.lua");
    private static final DefaultRedisScript<Long> CONFIRM = script("confirm-order.lua");
    private static final DefaultRedisScript<Long> INDEX_LEGACY = script("index-legacy-reservation.lua");

    private final StringRedisTemplate redis;
    private final long timeoutMillis;

    public OrderReservations(StringRedisTemplate redis,
                             @Value("${localservice.seckill.reservation-timeout-ms:120000}") long timeoutMillis) {
        if (timeoutMillis <= 0) {
            throw new IllegalArgumentException("Flash-sale reservation timeout must be positive");
        }
        this.redis = redis;
        this.timeoutMillis = timeoutMillis;
    }

    public long reserve(VoucherOrder order) {
        long deadline = System.currentTimeMillis() + timeoutMillis;
        Long result = redis.execute(RESERVE, keys(order), order.getUserId().toString(), owner(order),
                order.getId().toString(), Long.toString(deadline));
        if (result == null) {
            throw new IllegalStateException("Stock reservation returned no result");
        }
        return result;
    }

    public boolean reject(VoucherOrder order) {
        return reject(order, "");
    }

    public boolean rejectExpired(VoucherOrder order) {
        return reject(order, Long.toString(System.currentTimeMillis()));
    }

    private boolean reject(VoucherOrder order, String cutoff) {
        Long result = redis.execute(REJECT, keys(order), order.getUserId().toString(), owner(order),
                order.getId().toString(), cutoff);
        if (result == null) {
            throw new IllegalStateException("Stock release returned no result");
        }
        return result == 1;
    }

    public void confirm(VoucherOrder order) {
        Long result = redis.execute(CONFIRM, keys(order), order.getUserId().toString(), owner(order),
                order.getId().toString());
        if (result == null) {
            throw new IllegalStateException("Reservation confirmation returned no result");
        }
    }

    public Set<String> dueOrderIds(int limit) {
        Set<String> ids = redis.opsForZSet().rangeByScore(PENDING_INDEX, 0, System.currentTimeMillis(), 0, limit);
        return ids == null ? Collections.emptySet() : ids;
    }

    public VoucherOrder pendingOrder(long id) {
        String state = status(id);
        if (state == null || !state.endsWith(":Pending")) {
            return null;
        }
        String[] fields = state.split(":");
        return new VoucherOrder().setId(id).setUserId(Long.parseLong(fields[0]))
                .setVoucherId(Long.parseLong(fields[1]));
    }

    public void indexLegacyReservations() {
        ScanOptions options = ScanOptions.scanOptions().match(STATUS_PREFIX + "*").count(100).build();
        try (Cursor<String> keys = redis.scan(options)) {
            while (keys.hasNext()) {
                String key = keys.next();
                redis.execute(INDEX_LEGACY, Arrays.asList(key, PENDING_INDEX), key.substring(STATUS_PREFIX.length()),
                        Long.toString(System.currentTimeMillis()), Long.toString(timeoutMillis));
            }
        }
    }

    public boolean isPending(VoucherOrder order) {
        return (owner(order) + ":Pending").equals(status(order.getId()));
    }

    public String status(long id) {
        return redis.opsForValue().get(statusKey(id));
    }

    private List<String> keys(VoucherOrder order) {
        return Arrays.asList(SECKILL_STOCK_KEY + order.getVoucherId(),
                "seckill:order:" + order.getVoucherId(), statusKey(order.getId()), PENDING_INDEX);
    }

    private String owner(VoucherOrder order) {
        return order.getUserId() + ":" + order.getVoucherId();
    }

    private String statusKey(long orderId) {
        return STATUS_PREFIX + orderId;
    }

    private static DefaultRedisScript<Long> script(String path) {
        DefaultRedisScript<Long> script = new DefaultRedisScript<>();
        script.setLocation(new ClassPathResource(path));
        script.setResultType(Long.class);
        return script;
    }
}
