package com.snidel.store.realtime;

import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.order.entity.Order;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.payment.api.PaymentMethod;
import com.snidel.store.payment.api.PaymentStatus;
import com.snidel.store.shared.event.GiftClaimedEvent;
import com.snidel.store.shared.event.OrderPlacedEvent;
import com.snidel.store.shared.event.OrderStatusChangedEvent;
import com.snidel.store.shared.event.PaymentWebhookVerifiedEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RealtimeDomainEventListenerTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final String ORDER_CODE = "SO-2026-ABCDEFGH";

    @Mock
    private RealtimeEventHub eventHub;
    @Mock
    private OrderRepository orderRepository;

    private RealtimeDomainEventListener listener;

    @BeforeEach
    void setUp() {
        listener = new RealtimeDomainEventListener(
                eventHub, orderRepository, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static Order order(OrderStatus status, PaymentStatus paymentStatus) {
        Order order = Order.builder()
                .orderCode(ORDER_CODE)
                .userId(7L)
                .status(status)
                .paymentMethod(PaymentMethod.SEPAY)
                .paymentStatus(paymentStatus)
                .subtotal(new BigDecimal("1500000"))
                .totalAmount(new BigDecimal("1500000"))
                .recipientName("Tran Binh")
                .recipientPhone("0901234567")
                .shippingAddressSnapshot("12 Le Loi")
                .build();
        order.setId(42L);
        return order;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> captureMap(ArgumentCaptor<Object> captor) {
        return (Map<String, Object>) captor.getValue();
    }

    @Test
    void onPaymentWebhookVerified_fullyPaid_emitsPaymentUpdateAndAdminNotification() {
        when(orderRepository.findById(42L)).thenReturn(Optional.of(order(OrderStatus.PENDING, PaymentStatus.PAID)));

        listener.onPaymentWebhookVerified(new PaymentWebhookVerifiedEvent(
                42L, ORDER_CODE, 1L, new BigDecimal("1500000"), false, true));

        ArgumentCaptor<Object> orderPayloadCaptor = ArgumentCaptor.forClass(Object.class);
        verify(eventHub).sendOrderEvent(eq(ORDER_CODE), eq("payment_update"), orderPayloadCaptor.capture());
        Map<String, Object> orderPayload = captureMap(orderPayloadCaptor);
        assertThat(orderPayload)
                .containsEntry("orderCode", ORDER_CODE)
                .containsEntry("paymentStatus", "PAID")
                .containsEntry("orderStatus", "PENDING")
                .containsEntry("fullyPaid", true)
                .containsEntry("updatedAt", NOW);
        assertThat((BigDecimal) orderPayload.get("amount")).isEqualByComparingTo("1500000");

        ArgumentCaptor<Object> adminPayloadCaptor = ArgumentCaptor.forClass(Object.class);
        verify(eventHub).sendAdminEvent(eq("admin_notification"), adminPayloadCaptor.capture());
        Map<String, Object> adminPayload = captureMap(adminPayloadCaptor);
        assertThat(adminPayload).containsEntry("type", "PAYMENT_PAID").containsEntry("orderCode", ORDER_CODE);
    }

    @Test
    void onPaymentWebhookVerified_partiallyPaid_emitsPartiallyPaidStatus() {
        when(orderRepository.findById(42L))
                .thenReturn(Optional.of(order(OrderStatus.PENDING, PaymentStatus.PARTIALLY_PAID)));

        listener.onPaymentWebhookVerified(new PaymentWebhookVerifiedEvent(
                42L, ORDER_CODE, 1L, new BigDecimal("450000"), false, false));

        ArgumentCaptor<Object> orderPayloadCaptor = ArgumentCaptor.forClass(Object.class);
        verify(eventHub).sendOrderEvent(eq(ORDER_CODE), eq("payment_update"), orderPayloadCaptor.capture());
        Map<String, Object> orderPayload = captureMap(orderPayloadCaptor);
        assertThat(orderPayload).containsEntry("paymentStatus", "PARTIALLY_PAID").containsEntry("fullyPaid", false);
    }

    @Test
    void onOrderPlaced_emitsAdminNewOrderNotification() {
        listener.onOrderPlaced(new OrderPlacedEvent(
                42L, ORDER_CODE, 7L, null, new BigDecimal("1500000"), "SEPAY"));

        ArgumentCaptor<Object> adminPayloadCaptor = ArgumentCaptor.forClass(Object.class);
        verify(eventHub).sendAdminEvent(eq("admin_notification"), adminPayloadCaptor.capture());
        Map<String, Object> payload = captureMap(adminPayloadCaptor);
        assertThat(payload).containsEntry("type", "NEW_ORDER").containsEntry("orderCode", ORDER_CODE);
    }

    @Test
    void onOrderStatusChanged_emitsOrderUpdateAndAdminNotification() {
        when(orderRepository.findById(42L))
                .thenReturn(Optional.of(order(OrderStatus.CONFIRMED, PaymentStatus.PAID)));

        listener.onOrderStatusChanged(new OrderStatusChangedEvent(
                42L, ORDER_CODE, 7L, null, "PENDING", "CONFIRMED", "PAID"));

        ArgumentCaptor<Object> orderPayloadCaptor = ArgumentCaptor.forClass(Object.class);
        verify(eventHub).sendOrderEvent(eq(ORDER_CODE), eq("order_update"), orderPayloadCaptor.capture());
        Map<String, Object> orderPayload = captureMap(orderPayloadCaptor);
        assertThat(orderPayload)
                .containsEntry("orderCode", ORDER_CODE)
                .containsEntry("orderStatus", "CONFIRMED")
                .containsEntry("paymentStatus", "PAID");

        ArgumentCaptor<Object> adminPayloadCaptor = ArgumentCaptor.forClass(Object.class);
        verify(eventHub).sendAdminEvent(eq("admin_notification"), adminPayloadCaptor.capture());
        assertThat(captureMap(adminPayloadCaptor)).containsEntry("type", "ORDER_UPDATED");
    }

    @Test
    void onGiftClaimed_emitsAdminGiftClaimedNotification() {
        listener.onGiftClaimed(new GiftClaimedEvent(100L, "gift_abc", 42L, ORDER_CODE, "Tran Binh"));

        ArgumentCaptor<Object> adminPayloadCaptor = ArgumentCaptor.forClass(Object.class);
        verify(eventHub).sendAdminEvent(eq("admin_notification"), adminPayloadCaptor.capture());
        Map<String, Object> payload = captureMap(adminPayloadCaptor);
        assertThat(payload)
                .containsEntry("type", "GIFT_CLAIMED")
                .containsEntry("orderCode", ORDER_CODE)
                .containsEntry("referenceCode", "gift_abc");
        verify(eventHub, org.mockito.Mockito.never()).sendOrderEvent(any(), any(), any());
    }
}
