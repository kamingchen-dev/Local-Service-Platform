package com.localservice.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.localservice.dto.Result;
import com.localservice.entity.SeckillVoucher;
import com.localservice.entity.Voucher;
import com.localservice.entity.VoucherOrder;
import com.localservice.mapper.VoucherOrderMapper;
import com.localservice.rabbitmq.MQSender;
import com.localservice.service.ISeckillVoucherService;
import com.localservice.service.IVoucherOrderService;
import com.localservice.service.IVoucherService;
import com.localservice.service.OrderReservations;
import com.localservice.service.SeckillOrderProcessor;
import com.localservice.utils.RedisIdWorker;
import com.localservice.utils.UserHolder;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static com.localservice.utils.RedisConstants.SECKILL_STOCK_KEY;

@Slf4j
@Service
public class VoucherOrderServiceImpl extends ServiceImpl<VoucherOrderMapper, VoucherOrder>
        implements IVoucherOrderService {
    private final RedisIdWorker ids;
    private final MQSender sender;
    private final StringRedisTemplate redis;
    private final ISeckillVoucherService flashSales;
    private final IVoucherService vouchers;
    private final OrderReservations reservations;
    private final SeckillOrderProcessor seckillOrders;
    private final RedissonClient redisson;
    private final TransactionTemplate transactions;
    private final Cache<Long, SeckillVoucher> schedules = Caffeine.newBuilder()
            .maximumSize(1_000).expireAfterWrite(30, TimeUnit.SECONDS).build();

    public VoucherOrderServiceImpl(RedisIdWorker ids, MQSender sender, StringRedisTemplate redis,
                                   ISeckillVoucherService flashSales, IVoucherService vouchers,
                                   OrderReservations reservations, SeckillOrderProcessor seckillOrders,
                                   RedissonClient redisson,
                                   TransactionTemplate transactions) {
        this.ids = ids;
        this.sender = sender;
        this.redis = redis;
        this.flashSales = flashSales;
        this.vouchers = vouchers;
        this.reservations = reservations;
        this.seckillOrders = seckillOrders;
        this.redisson = redisson;
        this.transactions = transactions;
    }

    @Override
    public Result seckillVoucher(Long voucherId) {
        SeckillVoucher sale = schedules.get(voucherId, flashSales::getById);
        if (sale == null) {
            return Result.fail("Flash sale not found.");
        }
        LocalDateTime now = LocalDateTime.now();
        if (sale.getBeginTime() == null || now.isBefore(sale.getBeginTime())) {
            return Result.fail("The flash sale has not started.");
        }
        if (sale.getEndTime() == null || !now.isBefore(sale.getEndTime())) {
            return Result.fail("The flash sale has ended.");
        }

        String stockKey = SECKILL_STOCK_KEY + voucherId;
        if (!Boolean.TRUE.equals(redis.hasKey(stockKey))) {
            SeckillVoucher current = flashSales.getById(voucherId);
            if (current == null) {
                return Result.fail("Flash sale not found.");
            }
            redis.opsForValue().setIfAbsent(stockKey, current.getStock().toString());
        }
        VoucherOrder order = orderFor(voucherId);
        long decision = reservations.reserve(order);
        if (decision != 0) {
            return Result.fail(decision == 1 ? "Voucher out of stock." : "You already ordered this voucher.");
        }
        try {
            CorrelationData correlation = sender.sendSeckillMessage(order);
            correlation.getFuture().addCallback(confirm -> {
                // A return or NACK can coexist with an earlier attempt that reached a queue.
                if (correlation.getReturnedMessage() != null) {
                    log.warn("Order {} publish was returned; awaiting reservation reconciliation", order.getId());
                } else if (!confirm.isAck()) {
                    log.warn("Order {} publish was negatively acknowledged; awaiting reservation reconciliation ({})",
                            order.getId(), confirm.getReason());
                }
            }, error -> log.warn("Confirmation unavailable for order {}", order.getId(), error));
        } catch (JsonProcessingException ex) {
            log.warn("Order {} could not be serialized before publishing", order.getId(), ex);
            if (rejectUnsentOrder(order)) {
                return Result.fail("Ordering is temporarily unavailable. Please try again.");
            }
        } catch (AmqpException ex) {
            // The deadline index also covers a confirm that never arrives or a process failure here.
            log.warn("Delivery cannot yet be confirmed for order {}", order.getId(), ex);
        }
        return Result.ok(order.getId().toString());
    }

    @Override
    public Result claim(Long voucherId) {
        Voucher voucher = vouchers.getById(voucherId);
        if (voucher == null || !Integer.valueOf(0).equals(voucher.getType())
                || !Integer.valueOf(1).equals(voucher.getStatus())) {
            return Result.fail("This voucher is unavailable.");
        }
        VoucherOrder order = orderFor(voucherId);
        RLock lock = redisson.getLock("lock:claim:" + order.getUserId() + ":" + voucherId);
        lock.lock();
        try {
            return transactions.execute(tx -> {
                if (query().eq("user_id", order.getUserId()).eq("voucher_id", voucherId).count() > 0) {
                    return Result.fail("You already claimed this voucher.");
                }
                if (!save(order)) {
                    throw new IllegalStateException("Voucher claim could not be stored");
                }
                return Result.ok(order.getId().toString());
            });
        } finally {
            lock.unlock();
        }
    }

    @Override
    public Result status(Long id) {
        long userId = UserHolder.getUser().getId();
        VoucherOrder order = getById(id);
        if (order != null && order.getUserId() == userId) {
            return Result.ok(orderView(id, order.getVoucherId(), "Confirmed", order.getCreateTime()));
        }
        String cached = reservations.status(id);
        if (cached != null) {
            String[] fields = cached.split(":");
            if (fields.length == 3 && fields[0].equals(Long.toString(userId))) {
                return Result.ok(orderView(id, Long.parseLong(fields[1]), fields[2], null));
            }
        }
        return Result.fail("Order not found.");
    }

    @Override
    public Result myOrders(int current) {
        if (current < 1) {
            return Result.fail("Enter a valid page.");
        }
        Page<VoucherOrder> page = query().eq("user_id", UserHolder.getUser().getId())
                .orderByDesc("id").page(new Page<>(current, 10));
        return Result.ok(page.getRecords().stream()
                .map(order -> orderView(order.getId(), order.getVoucherId(), "Confirmed", order.getCreateTime()))
                .collect(Collectors.toList()), page.getTotal());
    }

    private VoucherOrder orderFor(long voucherId) {
        return new VoucherOrder().setId(ids.nextId("order"))
                .setVoucherId(voucherId).setUserId(UserHolder.getUser().getId());
    }

    private Map<String, Object> orderView(long id, long voucherId, String status, LocalDateTime created) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", Long.toString(id));
        result.put("voucherId", voucherId);
        result.put("status", status);
        result.put("createdAt", created);
        Voucher voucher = vouchers.getById(voucherId);
        result.put("title", voucher == null ? "Voucher " + voucherId : voucher.getTitle());
        return result;
    }

    private boolean rejectUnsentOrder(VoucherOrder order) {
        try {
            return seckillOrders.rejectIfUnstored(order);
        } catch (RuntimeException ex) {
            log.warn("Reservation cleanup deferred for unsent order {}", order.getId(), ex);
            return false;
        }
    }
}
