package com.localservice.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.localservice.entity.SeckillVoucher;
import com.localservice.entity.VoucherOrder;
import com.localservice.mapper.VoucherOrderMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Slf4j
@Service
public class SeckillOrderProcessor {
    private final VoucherOrderMapper orders;
    private final ISeckillVoucherService stock;
    private final OrderReservations reservations;

    public SeckillOrderProcessor(VoucherOrderMapper orders, ISeckillVoucherService stock,
                                 OrderReservations reservations) {
        this.orders = orders;
        this.stock = stock;
        this.reservations = reservations;
    }

    @Transactional
    public boolean persist(VoucherOrder order) {
        SeckillVoucher sale = lockSale(order);
        if (confirmStoredOrder(order.getId())) {
            return false;
        }
        if (!reservations.isPending(order) || reservations.rejectExpired(order)) {
            return false;
        }
        boolean duplicate = orders.selectCount(Wrappers.<VoucherOrder>lambdaQuery()
                .eq(VoucherOrder::getUserId, order.getUserId())
                .eq(VoucherOrder::getVoucherId, order.getVoucherId())) > 0;
        if (sale == null || sale.getStock() <= 0 || duplicate) {
            reservations.reject(order);
            return false;
        }
        boolean available = stock.update().setSql("stock = stock - 1")
                .eq("voucher_id", order.getVoucherId()).gt("stock", 0).update();
        if (!available || orders.insert(order) != 1) {
            throw new IllegalStateException("Voucher order could not be stored");
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    reservations.confirm(order);
                } catch (RuntimeException ex) {
                    log.warn("Reservation cleanup deferred for committed order {}", order.getId(), ex);
                }
            }
        });
        return true;
    }

    @Transactional
    public boolean rejectIfUnstored(VoucherOrder order) {
        lockSale(order);
        return !confirmStoredOrder(order.getId()) && reservations.reject(order);
    }

    @Transactional
    public boolean reconcileExpired(VoucherOrder order) {
        lockSale(order);
        return !confirmStoredOrder(order.getId()) && reservations.rejectExpired(order);
    }

    private boolean confirmStoredOrder(long orderId) {
        VoucherOrder stored = orders.selectById(orderId);
        if (stored == null) {
            return false;
        }
        reservations.confirm(stored);
        return true;
    }

    private SeckillVoucher lockSale(VoucherOrder order) {
        // Serialize persistence and compensation on the same stock row until commit.
        return stock.lambdaQuery().eq(SeckillVoucher::getVoucherId, order.getVoucherId())
                .last("FOR UPDATE").one();
    }
}
