package com.snidel.store.inventory.scheduler;

import com.snidel.store.inventory.repository.InventoryReservationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReservationExpirationSchedulerTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    @Mock
    private InventoryReservationRepository reservationRepository;

    @Test
    void expireReservations_callsRepositoryWithClockNow() {
        ReservationExpirationScheduler scheduler = new ReservationExpirationScheduler(
                reservationRepository, Clock.fixed(NOW, ZoneOffset.UTC));
        when(reservationRepository.expireOverdue(NOW)).thenReturn(2);

        scheduler.expireReservations();

        verify(reservationRepository).expireOverdue(NOW);
    }

    @Test
    void expireReservations_swallowsRepositoryErrors() {
        ReservationExpirationScheduler scheduler = new ReservationExpirationScheduler(
                reservationRepository, Clock.fixed(NOW, ZoneOffset.UTC));
        when(reservationRepository.expireOverdue(NOW)).thenThrow(new RuntimeException("db down"));

        assertThatCode(scheduler::expireReservations).doesNotThrowAnyException();
    }
}
