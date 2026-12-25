package com.snidel.store.inventory.scheduler;

import com.snidel.store.inventory.repository.InventoryReservationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;

@Slf4j
@Component
@RequiredArgsConstructor
public class ReservationExpirationScheduler {

    private final InventoryReservationRepository reservationRepository;
    private final Clock clock;

    @Scheduled(fixedDelay = 60000)
    public void expireReservations() {
        try {
            int expired = reservationRepository.expireOverdue(Instant.now(clock));
            if (expired > 0) {
                log.info("Expired {} overdue inventory reservations", expired);
            }
        } catch (Exception ex) {
            log.warn("Không thể dọn phiếu giữ chỗ tồn kho hết hạn: {}", ex.getMessage());
        }
    }
}
