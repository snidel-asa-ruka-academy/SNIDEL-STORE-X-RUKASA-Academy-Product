package com.snidel.store.inventory.service;

import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.entity.ProductVariant;
import com.snidel.store.catalog.repository.ProductVariantRepository;
import com.snidel.store.inventory.config.InventoryProperties;
import com.snidel.store.inventory.dto.request.CreateReservationRequest;
import com.snidel.store.inventory.dto.response.ReservationResponse;
import com.snidel.store.inventory.dto.response.ReservationStatusResponse;
import com.snidel.store.inventory.entity.InventoryReservation;
import com.snidel.store.inventory.repository.InventoryReservationRepository;
import com.snidel.store.shared.exception.ConflictException;
import com.snidel.store.shared.exception.NotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InventoryReservationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    @Mock
    private InventoryReservationRepository reservationRepository;
    @Mock
    private ProductVariantRepository productVariantRepository;

    private InventoryReservationService service;

    @BeforeEach
    void setUp() {
        service = new InventoryReservationService(
                reservationRepository,
                productVariantRepository,
                new InventoryProperties(15),
                Clock.fixed(NOW, ZoneOffset.UTC)
        );
    }

    private static ProductVariant variant(long id, int stock) {
        return variant(id, stock, CatalogStatus.ACTIVE);
    }

    private static ProductVariant variant(long id, int stock, CatalogStatus status) {
        ProductVariant variant = ProductVariant.builder()
                .productId(1L)
                .sku("SKU-" + id)
                .colorName("Kem")
                .colorHex("#F5F0E6")
                .size("M")
                .price(new java.math.BigDecimal("1500000"))
                .stock(stock)
                .status(status)
                .build();
        variant.setId(id);
        return variant;
    }

    private static CreateReservationRequest request(String sessionKey, long variantId, int quantity) {
        return new CreateReservationRequest(
                sessionKey,
                List.of(new CreateReservationRequest.ReservationItemInput(variantId, quantity))
        );
    }

    @Test
    void createReservation_success_persistsActiveReservationWithTtl() {
        when(productVariantRepository.findAllByIdInOrderByIdAscForUpdate(List.of(11L)))
                .thenReturn(List.of(variant(11L, 5)));
        when(reservationRepository.sumActiveReservedByOthers(11L, NOW, null)).thenReturn(1L);

        ReservationResponse response = service.createReservation(request("sess-1", 11L, 1));

        assertThat(response.reservationToken()).matches("[0-9a-f]{64}");
        assertThat(response.expiresAt()).isEqualTo(NOW.plusSeconds(900));
        assertThat(response.ttlSeconds()).isEqualTo(900L);
        assertThat(response.items()).hasSize(1);
        ReservationResponse.ReservationItemResponse item = response.items().get(0);
        assertThat(item.variantId()).isEqualTo(11L);
        assertThat(item.reservedQty()).isEqualTo(1);
        assertThat(item.availableAfter()).isEqualTo(3);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<InventoryReservation>> captor = ArgumentCaptor.forClass(List.class);
        verify(reservationRepository).saveAll(captor.capture());
        List<InventoryReservation> saved = captor.getValue();
        assertThat(saved).hasSize(1);
        InventoryReservation reservation = saved.get(0);
        assertThat(reservation.getReservationToken()).isEqualTo(response.reservationToken());
        assertThat(reservation.getSessionKey()).isEqualTo("sess-1");
        assertThat(reservation.getVariantId()).isEqualTo(11L);
        assertThat(reservation.getQuantity()).isEqualTo(1);
        assertThat(reservation.getStatus()).isEqualTo(InventoryReservation.STATUS_ACTIVE);
        assertThat(reservation.getExpiresAt()).isEqualTo(NOW.plusSeconds(900));
    }

    @Test
    void createReservation_mergesDuplicateVariantLines() {
        when(productVariantRepository.findAllByIdInOrderByIdAscForUpdate(List.of(11L)))
                .thenReturn(List.of(variant(11L, 5)));
        when(reservationRepository.sumActiveReservedByOthers(11L, NOW, null)).thenReturn(0L);
        CreateReservationRequest request = new CreateReservationRequest("sess-1", List.of(
                new CreateReservationRequest.ReservationItemInput(11L, 1),
                new CreateReservationRequest.ReservationItemInput(11L, 2)
        ));

        ReservationResponse response = service.createReservation(request);

        assertThat(response.items()).hasSize(1);
        assertThat(response.items().get(0).reservedQty()).isEqualTo(3);
        assertThat(response.items().get(0).availableAfter()).isEqualTo(2);
    }

    @Test
    void createReservation_locksVariantsInAscendingIdOrder() {
        when(productVariantRepository.findAllByIdInOrderByIdAscForUpdate(List.of(2L, 5L, 9L)))
                .thenReturn(List.of(variant(2L, 3), variant(5L, 3), variant(9L, 3)));
        when(reservationRepository.sumActiveReservedByOthers(any(), eq(NOW), isNull())).thenReturn(0L);
        CreateReservationRequest request = new CreateReservationRequest("sess-1", List.of(
                new CreateReservationRequest.ReservationItemInput(9L, 1),
                new CreateReservationRequest.ReservationItemInput(2L, 1),
                new CreateReservationRequest.ReservationItemInput(5L, 1)
        ));

        ReservationResponse response = service.createReservation(request);

        assertThat(response.items()).hasSize(3);
        verify(productVariantRepository).findAllByIdInOrderByIdAscForUpdate(List.of(2L, 5L, 9L));
    }

    @Test
    void createReservation_insufficientStock_throws409() {
        when(productVariantRepository.findAllByIdInOrderByIdAscForUpdate(List.of(11L)))
                .thenReturn(List.of(variant(11L, 1)));
        when(reservationRepository.sumActiveReservedByOthers(11L, NOW, null)).thenReturn(0L);

        assertThatThrownBy(() -> service.createReservation(request("sess-1", 11L, 2)))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("INSUFFICIENT_STOCK");
        verify(reservationRepository, never()).saveAll(any());
    }

    @Test
    void createReservation_existingReservationsReduceAvailability() {
        when(productVariantRepository.findAllByIdInOrderByIdAscForUpdate(List.of(11L)))
                .thenReturn(List.of(variant(11L, 2)));
        when(reservationRepository.sumActiveReservedByOthers(11L, NOW, null)).thenReturn(2L);

        assertThatThrownBy(() -> service.createReservation(request("sess-1", 11L, 1)))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("INSUFFICIENT_STOCK");
        verify(reservationRepository, never()).saveAll(any());
    }

    @Test
    void createReservation_inactiveVariant_throws409VariantUnavailable() {
        when(productVariantRepository.findAllByIdInOrderByIdAscForUpdate(List.of(11L)))
                .thenReturn(List.of(variant(11L, 5, CatalogStatus.HIDDEN)));

        assertThatThrownBy(() -> service.createReservation(request("sess-1", 11L, 1)))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("VARIANT_UNAVAILABLE");
        verify(reservationRepository, never()).saveAll(any());
    }

    @Test
    void createReservation_missingVariant_throws404() {
        when(productVariantRepository.findAllByIdInOrderByIdAscForUpdate(List.of(11L)))
                .thenReturn(List.of());

        assertThatThrownBy(() -> service.createReservation(request("sess-1", 11L, 1)))
                .isInstanceOf(NotFoundException.class)
                .extracting("code").isEqualTo("VARIANT_NOT_FOUND");
        verify(reservationRepository, never()).saveAll(any());
    }

    @Test
    void createReservation_concurrentTwoThreadsStockOne_onlyOneSucceeds() throws Exception {
        // Mock FOR UPDATE as a row lock held until transaction end (commit or rollback).
        java.util.concurrent.locks.ReentrantLock rowLock = new java.util.concurrent.locks.ReentrantLock();
        when(productVariantRepository.findAllByIdInOrderByIdAscForUpdate(anyCollection()))
                .thenAnswer(inv -> {
                    rowLock.lock();
                    return List.of(variant(11L, 1));
                });
        AtomicInteger reserved = new AtomicInteger(0);
        when(reservationRepository.sumActiveReservedByOthers(eq(11L), eq(NOW), isNull()))
                .thenAnswer(inv -> (long) reserved.get());
        when(reservationRepository.saveAll(any())).thenAnswer(inv -> {
            Iterable<InventoryReservation> saved = inv.getArgument(0);
            java.util.List<InventoryReservation> result = new java.util.ArrayList<>();
            for (InventoryReservation r : saved) {
                reserved.addAndGet(r.getQuantity());
                result.add(r);
            }
            return result;
        });

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<String> first = pool.submit(() -> attemptReservation(start, "sess-a", rowLock));
            Future<String> second = pool.submit(() -> attemptReservation(start, "sess-b", rowLock));
            start.countDown();
            String r1 = first.get(5, TimeUnit.SECONDS);
            String r2 = second.get(5, TimeUnit.SECONDS);

            assertThat(List.of(r1, r2)).containsExactlyInAnyOrder("OK", "INSUFFICIENT_STOCK");
            assertThat(reserved.get()).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void createReservation_sameSessionKey_releasesPriorActiveAndSucceedsOnLastUnit() {
        when(productVariantRepository.findAllByIdInOrderByIdAscForUpdate(List.of(11L)))
                .thenReturn(List.of(variant(11L, 1)));
        AtomicInteger reserved = new AtomicInteger(0);
        when(reservationRepository.sumActiveReservedByOthers(eq(11L), eq(NOW), isNull()))
                .thenAnswer(inv -> (long) reserved.get());
        when(reservationRepository.releaseBySessionKey("sess-1", NOW)).thenAnswer(inv -> {
            int released = reserved.get();
            reserved.set(0);
            return released;
        });
        when(reservationRepository.saveAll(any())).thenAnswer(inv -> {
            Iterable<InventoryReservation> saved = inv.getArgument(0);
            java.util.List<InventoryReservation> result = new java.util.ArrayList<>();
            for (InventoryReservation r : saved) {
                reserved.addAndGet(r.getQuantity());
                result.add(r);
            }
            return result;
        });

        ReservationResponse first = service.createReservation(request("sess-1", 11L, 1));
        ReservationResponse second = service.createReservation(request("sess-1", 11L, 1));

        assertThat(first.items().get(0).availableAfter()).isZero();
        assertThat(second.items().get(0).availableAfter()).isZero();
        assertThat(reserved.get()).isEqualTo(1);
        verify(reservationRepository, org.mockito.Mockito.times(2)).releaseBySessionKey("sess-1", NOW);
    }

    private String attemptReservation(CountDownLatch start, String sessionKey,
                                      java.util.concurrent.locks.ReentrantLock rowLock) throws InterruptedException {
        start.await();
        boolean locked = false;
        try {
            service.createReservation(request(sessionKey, 11L, 1));
            locked = rowLock.isHeldByCurrentThread();
            return "OK";
        } catch (ConflictException ex) {
            locked = rowLock.isHeldByCurrentThread();
            return ex.getCode();
        } finally {
            if (locked) {
                rowLock.unlock();
            }
        }
    }

    @Test
    void getReservation_active_returnsRemainingSeconds() {
        InventoryReservation reservation = InventoryReservation.builder()
                .reservationToken("tok")
                .sessionKey("sess")
                .variantId(11L)
                .quantity(1)
                .status(InventoryReservation.STATUS_ACTIVE)
                .expiresAt(NOW.plusSeconds(600))
                .build();
        when(reservationRepository.findFirstByReservationTokenOrderByIdAsc("tok"))
                .thenReturn(Optional.of(reservation));

        ReservationStatusResponse response = service.getReservation("tok");

        assertThat(response.reservationToken()).isEqualTo("tok");
        assertThat(response.status()).isEqualTo(InventoryReservation.STATUS_ACTIVE);
        assertThat(response.expiresAt()).isEqualTo(NOW.plusSeconds(600));
        assertThat(response.remainingSeconds()).isEqualTo(600L);
    }

    @Test
    void getReservation_overdueActive_reportsExpiredWithZeroRemaining() {
        InventoryReservation reservation = InventoryReservation.builder()
                .reservationToken("tok")
                .sessionKey("sess")
                .variantId(11L)
                .quantity(1)
                .status(InventoryReservation.STATUS_ACTIVE)
                .expiresAt(NOW.minusSeconds(5))
                .build();
        when(reservationRepository.findFirstByReservationTokenOrderByIdAsc("tok"))
                .thenReturn(Optional.of(reservation));

        ReservationStatusResponse response = service.getReservation("tok");

        assertThat(response.status()).isEqualTo(InventoryReservation.STATUS_EXPIRED);
        assertThat(response.remainingSeconds()).isZero();
    }

    @Test
    void getReservation_missing_throws404() {
        when(reservationRepository.findFirstByReservationTokenOrderByIdAsc("missing"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getReservation("missing"))
                .isInstanceOf(NotFoundException.class)
                .extracting("code").isEqualTo("RESERVATION_NOT_FOUND");
    }

    @Test
    void releaseReservation_delegatesToRepositoryWithNow() {
        service.releaseReservation("tok");

        verify(reservationRepository).releaseByReservationToken("tok", NOW);
    }

    @Test
    void consumeReservations_delegatesAndSkipsBlankToken() {
        service.consumeReservations("tok", 99L);
        verify(reservationRepository).consumeByReservationToken("tok", 99L, NOW);

        service.consumeReservations("  ", 99L);
        service.consumeReservations(null, 99L);
        verifyNoMoreInteractions(reservationRepository);
    }

    @Test
    void expireReservations_returnsExpiredCount() {
        when(reservationRepository.expireOverdue(NOW)).thenReturn(3);

        assertThat(service.expireReservations()).isEqualTo(3);
    }

    @Test
    void computeAvailableStock_clampsAtZeroAndSubstitutesNullExclusion() {
        ProductVariant variant = variant(11L, 5);
        when(reservationRepository.sumActiveReservedByOthers(11L, NOW, null)).thenReturn(2L);
        assertThat(service.computeAvailableStock(variant, null, NOW)).isEqualTo(3);

        when(reservationRepository.sumActiveReservedByOthers(11L, NOW, "tok")).thenReturn(9L);
        assertThat(service.computeAvailableStock(variant, "tok", NOW)).isZero();
    }

    @Test
    void lockVariantsInOrder_emptyOrNull_returnsEmptyWithoutQuery() {
        assertThat(service.lockVariantsInOrder(List.of())).isEmpty();
        assertThat(service.lockVariantsInOrder(null)).isEmpty();
        verifyNoInteractions(productVariantRepository);
    }

    @Test
    void lockVariantsInOrder_returnsMapByIdSorted() {
        ProductVariant v2 = variant(2L, 1);
        ProductVariant v9 = variant(9L, 1);
        when(productVariantRepository.findAllByIdInOrderByIdAscForUpdate(List.of(2L, 9L)))
                .thenReturn(List.of(v2, v9));

        Map<Long, ProductVariant> locked = service.lockVariantsInOrder(List.of(9L, 2L, 9L));

        assertThat(locked).containsEntry(2L, v2).containsEntry(9L, v9);
    }
}
