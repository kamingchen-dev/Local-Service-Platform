package com.localservice.service;

import com.localservice.entity.VoucherOrder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Set;

@Slf4j
@Component
public class OrderReservationReconciler {
    private static final int BATCH_SIZE = 100;

    private final OrderReservations reservations;
    private final SeckillOrderProcessor orders;
    private boolean legacyIndexed;

    public OrderReservationReconciler(OrderReservations reservations, SeckillOrderProcessor orders) {
        this.reservations = reservations;
        this.orders = orders;
    }

    @Scheduled(fixedDelayString = "${localservice.seckill.reconcile-delay-ms:5000}")
    public void reconcileDueReservations() {
        Set<String> due;
        try {
            if (!legacyIndexed) {
                reservations.indexLegacyReservations();
                legacyIndexed = true;
            }
            due = reservations.dueOrderIds(BATCH_SIZE);
        } catch (RuntimeException ex) {
            log.warn("Unable to read pending flash-sale reservations", ex);
            return;
        }

        for (String id : due) {
            try {
                VoucherOrder order = reservations.pendingOrder(Long.parseLong(id));
                if (order != null && orders.reconcileExpired(order)) {
                    log.info("Released expired flash-sale reservation {}", id);
                }
            } catch (RuntimeException ex) {
                log.warn("Reservation {} will be reconciled again", id, ex);
            }
        }
    }
}
