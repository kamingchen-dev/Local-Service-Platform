package com.hmdp.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.hmdp.entity.SeckillVoucher;
import com.hmdp.entity.VoucherOrder;
import com.hmdp.mapper.VoucherOrderMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
        if (orders.selectById(order.getId()) != null || !reservations.isPending(order)) {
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
        return true;
    }

    @Transactional
    public boolean rejectIfUnstored(VoucherOrder order) {
        lockSale(order);
        return orders.selectById(order.getId()) == null && reservations.reject(order);
    }

    private SeckillVoucher lockSale(VoucherOrder order) {
        // Serialize persistence and compensation on the same stock row until commit.
        return stock.lambdaQuery().eq(SeckillVoucher::getVoucherId, order.getVoucherId())
                .last("FOR UPDATE").one();
    }
}
