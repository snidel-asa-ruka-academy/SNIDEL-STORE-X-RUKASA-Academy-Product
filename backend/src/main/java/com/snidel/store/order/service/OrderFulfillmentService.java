package com.snidel.store.order.service;

import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.order.domain.ShipmentStatus;
import com.snidel.store.order.dto.request.RefundOrderRequest;
import com.snidel.store.order.dto.request.UpdateShipmentRequest;
import com.snidel.store.order.dto.request.UpsertShipmentRequest;
import com.snidel.store.order.dto.response.RefundResponse;
import com.snidel.store.order.dto.response.ShipmentResponse;
import com.snidel.store.order.entity.Order;
import com.snidel.store.order.entity.Shipment;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.order.repository.ShipmentRepository;
import com.snidel.store.payment.api.PaymentApi;
import com.snidel.store.payment.api.PaymentMethod;
import com.snidel.store.payment.api.PaymentStatus;
import com.snidel.store.payment.api.RefundResult;
import com.snidel.store.shared.exception.ConflictException;
import com.snidel.store.shared.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;

import static com.snidel.store.shared.util.Texts.normalizeBlankToNull;

@Service
@RequiredArgsConstructor
public class OrderFulfillmentService {

    private final OrderRepository orderRepository;
    private final ShipmentRepository shipmentRepository;
    private final IdentityApi identityApi;
    private final PaymentApi paymentApi;
    private final Clock clock;

    @Transactional
    public ShipmentResponse createShipment(String actorFirebaseUid, String orderCode, UpsertShipmentRequest request) {
        identityApi.requireActiveUser(actorFirebaseUid);
        Order order = orderRepository.findByOrderCodeForUpdate(orderCode)
                .orElseThrow(() -> new NotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng."));

        if ("GIFT".equals(order.getOrderType())
                && order.getStatus() == com.snidel.store.order.domain.OrderStatus.PENDING) {
            throw new ConflictException(
                    "GIFT_PENDING_CLAIM",
                    "Người nhận chưa chọn size và địa chỉ giao hàng."
            );
        }

        if (order.getStatus() != com.snidel.store.order.domain.OrderStatus.CONFIRMED
                && order.getStatus() != com.snidel.store.order.domain.OrderStatus.SHIPPING) {
            throw new ConflictException(
                    "INVALID_ORDER_STATE_FOR_SHIPMENT",
                    "Chỉ có thể tạo vận đơn cho đơn hàng ở trạng thái CONFIRMED hoặc SHIPPING."
            );
        }

        BigDecimal codAmount = request.codAmount() != null
                ? request.codAmount()
                : (order.getPaymentMethod() == PaymentMethod.COD ? order.getTotalAmount() : BigDecimal.ZERO);

        Shipment shipment = Shipment.builder()
                .orderId(order.getId())
                .carrier(request.carrier().trim())
                .trackingCode(normalizeBlankToNull(request.trackingCode()))
                .status(ShipmentStatus.CREATED)
                .shippingFeeActual(request.shippingFeeActual() != null ? request.shippingFeeActual() : BigDecimal.ZERO)
                .codAmount(codAmount)
                .build();
        Shipment saved = shipmentRepository.saveAndFlush(shipment);
        return OrderSupport.toShipmentResponse(saved);
    }

    @Transactional
    public ShipmentResponse updateShipment(String actorFirebaseUid, Long shipmentId, UpdateShipmentRequest request) {
        identityApi.requireActiveUser(actorFirebaseUid);
        Shipment shipment = shipmentRepository.findById(shipmentId)
                .orElseThrow(() -> new NotFoundException("SHIPMENT_NOT_FOUND", "Không tìm thấy vận đơn."));

        if (request.trackingCode() != null) {
            shipment.setTrackingCode(normalizeBlankToNull(request.trackingCode()));
        }
        if (request.status() != null) {
            shipment.setStatus(request.status());
            if (request.status() == ShipmentStatus.IN_TRANSIT && shipment.getShippedAt() == null) {
                shipment.setShippedAt(Instant.now(clock));
            }
            if (request.status() == ShipmentStatus.DELIVERED && shipment.getDeliveredAt() == null) {
                shipment.setDeliveredAt(Instant.now(clock));
            }
        }
        if (request.codCollectedAt() != null) {
            shipment.setCodCollectedAt(request.codCollectedAt());
            Order order = orderRepository.findByIdForUpdate(shipment.getOrderId()).orElse(null);
            if (order != null
                    && order.getPaymentMethod() == PaymentMethod.COD
                    && order.getPaymentStatus() == PaymentStatus.UNPAID) {
                order.setPaymentStatus(PaymentStatus.PAID);
                orderRepository.save(order);
                paymentApi.markCodPaymentSucceeded(order.getId(), request.codCollectedAt());
            }
        }
        if (request.codRemittedAt() != null) {
            shipment.setCodRemittedAt(request.codRemittedAt());
        }

        Shipment saved = shipmentRepository.saveAndFlush(shipment);
        return OrderSupport.toShipmentResponse(saved);
    }

    @Transactional
    public RefundResponse refundOrder(String actorFirebaseUid, String orderCode, RefundOrderRequest request) {
        identityApi.requireActiveUser(actorFirebaseUid);
        Order order = orderRepository.findByOrderCodeForUpdate(orderCode)
                .orElseThrow(() -> new NotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng."));

        if (order.getPaymentStatus() != PaymentStatus.PAID
                && order.getPaymentStatus() != PaymentStatus.PARTIALLY_REFUNDED) {
            throw new ConflictException(
                    "ORDER_NOT_REFUNDABLE",
                    "Chỉ có thể hoàn tiền cho đơn hàng đã thanh toán (PAID hoặc PARTIALLY_REFUNDED)."
            );
        }

        RefundResult result = paymentApi.recordManualRefund(
                order.getId(),
                order.getOrderCode(),
                order.getTotalAmount(),
                request.amount(),
                request.reason(),
                request.providerTransactionId()
        );

        order.setPaymentStatus(result.orderPaymentStatus());
        orderRepository.save(order);

        return new RefundResponse(
                result.transactionId(),
                result.orderCode(),
                result.type(),
                result.status(),
                result.amount(),
                result.orderPaymentStatus(),
                result.refundReason(),
                result.createdAt()
        );
    }
}
