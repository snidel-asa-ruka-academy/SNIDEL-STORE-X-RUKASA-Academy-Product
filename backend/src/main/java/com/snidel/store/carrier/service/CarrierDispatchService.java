package com.snidel.store.carrier.service;

import com.snidel.store.audit.service.AuditLogService;
import com.snidel.store.carrier.config.GhnProperties;
import com.snidel.store.carrier.dto.DispatchShipmentResponse;
import com.snidel.store.carrier.entity.ShipmentWebhookLog;
import com.snidel.store.carrier.repository.ShipmentWebhookLogRepository;
import com.snidel.store.order.domain.ActorType;
import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.order.domain.ShipmentStatus;
import com.snidel.store.order.entity.Order;
import com.snidel.store.order.entity.OrderStatusHistory;
import com.snidel.store.order.entity.Shipment;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.order.repository.OrderStatusHistoryRepository;
import com.snidel.store.order.repository.ShipmentRepository;
import com.snidel.store.payment.api.PaymentApi;
import com.snidel.store.payment.api.PaymentMethod;
import com.snidel.store.payment.api.PaymentStatus;
import com.snidel.store.shared.event.OrderStatusChangedEvent;
import com.snidel.store.shared.exception.ConflictException;
import com.snidel.store.shared.exception.NotFoundException;
import com.snidel.store.shared.exception.ServiceUnavailableException;
import com.snidel.store.shared.exception.UnauthorizedException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class CarrierDispatchService {

    private final OrderRepository orderRepository;
    private final ShipmentRepository shipmentRepository;
    private final OrderStatusHistoryRepository historyRepository;
    private final ShipmentWebhookLogRepository webhookLogRepository;
    private final ShippingCarrierAdapter carrierAdapter;
    private final GhnProperties ghnProperties;
    private final PaymentApi paymentApi;
    private final ApplicationEventPublisher eventPublisher;
    private final ObjectProvider<AuditLogService> auditLogProvider;
    private final Clock clock;

    @Transactional
    public DispatchShipmentResponse dispatchOrder(String actorFirebaseUid, String orderCode) {
        Order order = orderRepository.findByOrderCodeForUpdate(orderCode)
                .orElseThrow(() -> new NotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng."));
        if ("GIFT".equals(order.getOrderType()) && order.getStatus() == OrderStatus.PENDING) {
            throw new ConflictException("GIFT_PENDING_CLAIM", "Người nhận chưa chọn size và địa chỉ giao hàng.");
        }
        if (order.getStatus() != OrderStatus.CONFIRMED && order.getStatus() != OrderStatus.SHIPPING) {
            throw new ConflictException(
                    "INVALID_ORDER_STATE_FOR_SHIPMENT",
                    "Chỉ có thể tạo vận đơn cho đơn hàng ở trạng thái CONFIRMED hoặc SHIPPING."
            );
        }

        ShippingCarrierAdapter.DispatchResult result = carrierAdapter.dispatch(order);
        Instant now = Instant.now(clock);
        BigDecimal codAmount = order.getPaymentMethod() == PaymentMethod.COD ? order.getTotalAmount() : BigDecimal.ZERO;

        Shipment shipment = Shipment.builder()
                .orderId(order.getId())
                .carrier(result.carrier())
                .trackingCode(result.trackingCode())
                .status(ShipmentStatus.CREATED)
                .shippingFeeActual(order.getShippingFee() != null ? order.getShippingFee() : BigDecimal.ZERO)
                .codAmount(codAmount)
                .build();
        shipment.setProviderOrderCode(result.providerOrderCode());
        shipment.setLabelUrl(result.labelUrl());
        shipment.setSandbox(result.sandbox());
        Shipment saved = shipmentRepository.saveAndFlush(shipment);

        AuditLogService auditLog = auditLogProvider.getIfAvailable();
        if (auditLog != null && actorFirebaseUid != null) {
            auditLog.record(
                    actorFirebaseUid,
                    "SHIPMENT_DISPATCH",
                    "ORDER",
                    order.getOrderCode(),
                    null,
                    Map.of("carrier", result.carrier(), "trackingCode", result.trackingCode(), "sandbox", result.sandbox())
            );
        }
        return new DispatchShipmentResponse(
                saved.getId(), order.getOrderCode(), result.carrier(), result.trackingCode(),
                result.sandbox(), result.message(), codAmount, now
        );
    }

    @Transactional
    public Map<String, Object> processGhnWebhook(
            String providedSecret,
            String trackingCode,
            String rawStatus,
            String rawPayloadJson
    ) {
        if (!ghnProperties.hasWebhookSecret()) {
            throw new ServiceUnavailableException(
                    "CARRIER_WEBHOOK_NOT_CONFIGURED",
                    "Webhook hãng vận chuyển chưa được cấu hình (GHN_WEBHOOK_SECRET trống)."
            );
        }
        boolean validSig = providedSecret != null && MessageDigest.isEqual(
                ghnProperties.webhookSecret().getBytes(StandardCharsets.UTF_8),
                providedSecret.getBytes(StandardCharsets.UTF_8)
        );
        String normalizedStatus = rawStatus == null ? "UNKNOWN" : rawStatus.trim().toLowerCase(Locale.ROOT);
        if (!validSig) {
            webhookLogRepository.save(ShipmentWebhookLog.builder()
                    .carrier("GHN").trackingCode(trackingCode).eventStatus(normalizedStatus)
                    .payloadJson(rawPayloadJson).signatureValid(false).processed(false)
                    .errorMessage("Invalid webhook secret").build());
            throw new UnauthorizedException("INVALID_WEBHOOK_SECRET", "Chữ ký webhook không hợp lệ.");
        }

        if (trackingCode != null && webhookLogRepository.existsByCarrierAndTrackingCodeAndEventStatusAndProcessedTrue(
                "GHN", trackingCode, normalizedStatus)) {
            return Map.of("success", true, "idempotent", true);
        }

        Shipment shipment = trackingCode == null ? null : shipmentRepository.findByTrackingCode(trackingCode).orElse(null);
        Instant now = Instant.now(clock);
        if (shipment == null) {
            webhookLogRepository.save(ShipmentWebhookLog.builder()
                    .carrier("GHN").trackingCode(trackingCode).eventStatus(normalizedStatus)
                    .payloadJson(rawPayloadJson).signatureValid(true).processed(false)
                    .errorMessage("Shipment not found").build());
            return Map.of("success", true, "matched", false);
        }

        shipment.setRawStatus(normalizedStatus);
        shipment.setLastWebhookAt(now);
        Order order = orderRepository.findByIdForUpdate(shipment.getOrderId()).orElse(null);

        switch (normalizedStatus) {
            case "picked", "delivering" -> {
                shipment.setStatus(ShipmentStatus.IN_TRANSIT);
                if (shipment.getShippedAt() == null) shipment.setShippedAt(now);
                transitionOrderIfNeeded(order, OrderStatus.SHIPPING, "GHN webhook: " + normalizedStatus);
            }
            case "delivered" -> {
                shipment.setStatus(ShipmentStatus.DELIVERED);
                if (shipment.getDeliveredAt() == null) shipment.setDeliveredAt(now);
                if (order != null && order.getPaymentMethod() == PaymentMethod.COD
                        && order.getPaymentStatus() == PaymentStatus.UNPAID) {
                    order.setPaymentStatus(PaymentStatus.PAID);
                    paymentApi.markCodPaymentSucceeded(order.getId(), now);
                }
                transitionOrderIfNeeded(order, OrderStatus.COMPLETED, "GHN webhook: delivered");
            }
            case "delivery_fail", "return", "returned" -> {
                shipment.setStatus(ShipmentStatus.FAILED);
                transitionOrderIfNeeded(order, OrderStatus.DELIVERY_FAILED, "GHN webhook: " + normalizedStatus);
            }
            default -> {
                // Keep status unchanged for informational carrier events.
            }
        }
        shipmentRepository.save(shipment);
        webhookLogRepository.save(ShipmentWebhookLog.builder()
                .carrier("GHN").trackingCode(trackingCode).eventStatus(normalizedStatus)
                .payloadJson(rawPayloadJson).signatureValid(true).processed(true).build());
        return Map.of("success", true, "processed", true);
    }

    private void transitionOrderIfNeeded(Order order, OrderStatus target, String reason) {
        if (order == null || order.getStatus() == target) {
            return;
        }
        OrderStatus previous = order.getStatus();
        order.setStatus(target);
        orderRepository.save(order);
        historyRepository.save(OrderStatusHistory.builder()
                .orderId(order.getId()).fromStatus(previous).toStatus(target)
                .actorType(ActorType.SYSTEM).actorUserId(null).reason(reason).build());
        eventPublisher.publishEvent(new OrderStatusChangedEvent(
                order.getId(), order.getOrderCode(), order.getUserId(),
                order.getGuestEmail(), previous.name(), target.name(), reason
        ));
    }
}
