package com.hmdp.service;

import com.hmdp.entity.VoucherOrder;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.List;

import static com.hmdp.utils.RedisConstants.SECKILL_STOCK_KEY;

@Service
public class OrderReservations {
    private static final DefaultRedisScript<Long> RESERVE = script("seckill.lua");
    private static final DefaultRedisScript<Long> REJECT = script("reject-order.lua");

    private final StringRedisTemplate redis;

    public OrderReservations(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public long reserve(VoucherOrder order) {
        Long result = redis.execute(RESERVE, keys(order), order.getUserId().toString(), owner(order));
        if (result == null) {
            throw new IllegalStateException("Stock reservation returned no result");
        }
        return result;
    }

    public boolean reject(VoucherOrder order) {
        Long result = redis.execute(REJECT, keys(order), order.getUserId().toString(), owner(order));
        if (result == null) {
            throw new IllegalStateException("Stock release returned no result");
        }
        return result == 1;
    }

    public boolean isPending(VoucherOrder order) {
        return (owner(order) + ":Pending").equals(status(order.getId()));
    }

    public String status(long id) {
        return redis.opsForValue().get(statusKey(id));
    }

    private List<String> keys(VoucherOrder order) {
        return Arrays.asList(SECKILL_STOCK_KEY + order.getVoucherId(),
                "seckill:order:" + order.getVoucherId(), statusKey(order.getId()));
    }

    private String owner(VoucherOrder order) {
        return order.getUserId() + ":" + order.getVoucherId();
    }

    private String statusKey(long orderId) {
        return "seckill:status:" + orderId;
    }

    private static DefaultRedisScript<Long> script(String path) {
        DefaultRedisScript<Long> script = new DefaultRedisScript<>();
        script.setLocation(new ClassPathResource(path));
        script.setResultType(Long.class);
        return script;
    }
}
