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
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class InventoryReservationService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int TOKEN_BYTES = 32;

    private final InventoryReservationRepository reservationRepository;
    private final ProductVariantRepository productVariantRepository;
    private final InventoryProperties inventoryProperties;
    private final Clock clock;

    @Transactional
    public ReservationResponse createReservation(CreateReservationRequest request) {
        Instant now = Instant.now(clock);
        String sessionKey = request.checkoutSessionKey().trim();

        Map<Long, Integer> mergedQty = new LinkedHashMap<>();
        for (CreateReservationRequest.ReservationItemInput item : request.items()) {
            mergedQty.merge(item.variantId(), item.quantity(), Integer::sum);
        }

        Map<Long, ProductVariant> lockedVariants = lockVariantsInOrder(mergedQty.keySet());
        // Refresh /checkout with same session key must not self-block on the last unit.
        reservationRepository.releaseBySessionKey(sessionKey, now);
        String token = generateReservationToken();
        Instant expiresAt = now.plus(inventoryProperties.reservationTtlMinutes(), ChronoUnit.MINUTES);

        List<InventoryReservation> reservations = new ArrayList<>(mergedQty.size());
        List<ReservationResponse.ReservationItemResponse> responseItems = new ArrayList<>(mergedQty.size());

        for (Map.Entry<Long, Integer> entry : mergedQty.entrySet()) {
            Long variantId = entry.getKey();
            int qty = entry.getValue();
            ProductVariant variant = lockedVariants.get(variantId);
            if (variant == null) {
                throw new NotFoundException("VARIANT_NOT_FOUND", "Không tìm thấy phiên bản sản phẩm #" + variantId + ".");
            }
            if (variant.getStatus() != CatalogStatus.ACTIVE) {
                throw new ConflictException("VARIANT_UNAVAILABLE", "Sản phẩm hiện không còn kinh doanh.");
            }
            int available = computeAvailableStock(variant, null, now);
            if (available < qty) {
                throw new ConflictException("INSUFFICIENT_STOCK", "Số lượng sản phẩm trong kho không đủ.", "items");
            }
            reservations.add(InventoryReservation.builder()
                    .reservationToken(token)
                    .sessionKey(sessionKey)
                    .variantId(variantId)
                    .quantity(qty)
                    .status(InventoryReservation.STATUS_ACTIVE)
                    .expiresAt(expiresAt)
                    .build());
            responseItems.add(new ReservationResponse.ReservationItemResponse(
                    variantId, qty, available - qty));
        }

        reservationRepository.saveAll(reservations);
        long ttlSeconds = Duration.between(now, expiresAt).getSeconds();
        return new ReservationResponse(token, expiresAt, ttlSeconds, responseItems);
    }

    @Transactional(readOnly = true)
    public ReservationStatusResponse getReservation(String token) {
        InventoryReservation reservation = reservationRepository
                .findFirstByReservationTokenOrderByIdAsc(token)
                .orElseThrow(() -> new NotFoundException("RESERVATION_NOT_FOUND", "Không tìm thấy phiếu giữ chỗ tồn kho."));
        Instant now = Instant.now(clock);
        String status = reservation.getStatus();
        if (InventoryReservation.STATUS_ACTIVE.equals(status) && !now.isBefore(reservation.getExpiresAt())) {
            status = InventoryReservation.STATUS_EXPIRED;
        }
        long remaining = Math.max(0L, Duration.between(now, reservation.getExpiresAt()).getSeconds());
        return new ReservationStatusResponse(reservation.getReservationToken(), status, reservation.getExpiresAt(), remaining);
    }

    @Transactional
    public void releaseReservation(String token) {
        reservationRepository.releaseByReservationToken(token, Instant.now(clock));
    }

    @Transactional
    public void consumeReservations(String reservationToken, Long orderId) {
        if (reservationToken == null || reservationToken.isBlank()) {
            return;
        }
        reservationRepository.consumeByReservationToken(reservationToken.trim(), orderId, Instant.now(clock));
    }

    @Transactional
    public int expireReservations() {
        return reservationRepository.expireOverdue(Instant.now(clock));
    }

    @Transactional
    public Map<Long, ProductVariant> lockVariantsInOrder(Collection<Long> variantIds) {
        if (variantIds == null || variantIds.isEmpty()) {
            return Map.of();
        }
        List<Long> sortedIds = variantIds.stream()
                .filter(java.util.Objects::nonNull)
                .distinct()
                .sorted()
                .toList();
        if (sortedIds.isEmpty()) {
            return Map.of();
        }
        List<ProductVariant> locked = productVariantRepository.findAllByIdInOrderByIdAscForUpdate(sortedIds);
        if (locked == null) {
            return Map.of();
        }
        return locked.stream().collect(Collectors.toMap(ProductVariant::getId, Function.identity(), (a, b) -> a));
    }

    public int computeAvailableStock(ProductVariant variant, String excludeReservationToken, Instant now) {
        long reserved = reservationRepository.sumActiveReservedByOthers(
                variant.getId(), now, excludeReservationToken);
        long available = (long) variant.getStock() - reserved;
        return (int) Math.max(0L, available);
    }

    private String generateReservationToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(bytes);
        StringBuilder sb = new StringBuilder(TOKEN_BYTES * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }
}
