package com.snidel.store.carrier.service;

import com.snidel.store.audit.service.AuditLogService;
import com.snidel.store.carrier.config.GhnProperties;
import com.snidel.store.carrier.dto.DispatchShipmentResponse;
import com.snidel.store.carrier.repository.ShipmentWebhookLogRepository;
import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.order.domain.ShipmentStatus;
import com.snidel.store.order.entity.Order;
import com.snidel.store.order.entity.Shipment;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.order.repository.OrderStatusHistoryRepository;
import com.snidel.store.order.repository.ShipmentRepository;
import com.snidel.store.payment.api.PaymentApi;
import com.snidel.store.payment.api.PaymentMethod;
import com.snidel.store.payment.api.PaymentStatus;
import com.snidel.store.shared.exception.ServiceUnavailableException;
import com.snidel.store.shared.exception.UnauthorizedException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CarrierDispatchServiceTest {

    @Mock private OrderRepository orderRepository;
    @Mock private ShipmentRepository shipmentRepository;
    @Mock private OrderStatusHistoryRepository historyRepository;
    @Mock private ShipmentWebhookLogRepository webhookLogRepository;
    @Mock private PaymentApi paymentApi;
    @Mock private ApplicationEventPublisher eventPublisher;
    @Mock private ObjectProvider<AuditLogService> auditLogProvider;

    private final Clock clock = Clock.fixed(Instant.parse("2026-12-25T10:00:00Z"), ZoneOffset.UTC);

    @Test
    void dispatchOrder_withoutGhnToken_createsClearlyLabeledSandboxShipment() {
        GhnProperties props = new GhnProperties("", "", "https://dev.ghn.vn", "");
        CarrierDispatchService service = new CarrierDispatchService(
                orderRepository, shipmentRepository, historyRepository, webhookLogRepository,
                new DefaultShippingCarrierAdapter(props), props, paymentApi, eventPublisher, auditLogProvider, clock
        );
        Order order = Order.builder().orderCode("SNI-W18").status(OrderStatus.CONFIRMED)
                .paymentMethod(PaymentMethod.COD).totalAmount(new BigDecimal("1200000")).shippingFee(new BigDecimal("25000")).build();
        order.setId(10L);
        when(orderRepository.findByOrderCodeForUpdate("SNI-W18")).thenReturn(Optional.of(order));
        when(shipmentRepository.saveAndFlush(any(Shipment.class))).thenAnswer(inv -> {
            Shipment s = inv.getArgument(0);
            s.setId(99L);
            return s;
        });

        DispatchShipmentResponse res = service.dispatchOrder("admin-uid", "SNI-W18");

        assertThat(res.sandbox()).isTrue();
        assertThat(res.carrier()).isEqualTo("GHN_SANDBOX");
        assertThat(res.trackingCode()).isEqualTo("SBX-GHN-SNI-W18");
    }

    @Test
    void processGhnWebhook_rejects503WhenUnconfiguredAnd401WhenBadSecretAndCompletesOnDelivered() {
        GhnProperties unconfigured = new GhnProperties("", "", "https://dev.ghn.vn", "");
        CarrierDispatchService unconfService = new CarrierDispatchService(
                orderRepository, shipmentRepository, historyRepository, webhookLogRepository,
                new DefaultShippingCarrierAdapter(unconfigured), unconfigured, paymentApi, eventPublisher, auditLogProvider, clock
        );
        assertThatThrownBy(() -> unconfService.processGhnWebhook("x", "T1", "delivered", "{}"))
                .isInstanceOf(ServiceUnavailableException.class);

        GhnProperties configured = new GhnProperties("tok", "shop", "https://dev.ghn.vn", "secret-123");
        CarrierDispatchService service = new CarrierDispatchService(
                orderRepository, shipmentRepository, historyRepository, webhookLogRepository,
                new DefaultShippingCarrierAdapter(configured), configured, paymentApi, eventPublisher, auditLogProvider, clock
        );
        assertThatThrownBy(() -> service.processGhnWebhook("wrong", "T1", "delivered", "{}"))
                .isInstanceOf(UnauthorizedException.class);

        Shipment shipment = Shipment.builder().orderId(10L).carrier("GHN").trackingCode("GHN-1").status(ShipmentStatus.IN_TRANSIT).build();
        Order order = Order.builder().orderCode("SNI-10").status(OrderStatus.SHIPPING)
                .paymentMethod(PaymentMethod.COD).paymentStatus(PaymentStatus.UNPAID).totalAmount(new BigDecimal("500000")).build();
        order.setId(10L);
        when(webhookLogRepository.existsByCarrierAndTrackingCodeAndEventStatusAndProcessedTrue("GHN", "GHN-1", "delivered")).thenReturn(false);
        when(shipmentRepository.findByTrackingCode("GHN-1")).thenReturn(Optional.of(shipment));
        when(orderRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(order));

        Map<String, Object> result = service.processGhnWebhook("secret-123", "GHN-1", "delivered", "{}");

        assertThat(result).containsEntry("processed", true);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.COMPLETED);
        assertThat(order.getPaymentStatus()).isEqualTo(PaymentStatus.PAID);
    }
}
