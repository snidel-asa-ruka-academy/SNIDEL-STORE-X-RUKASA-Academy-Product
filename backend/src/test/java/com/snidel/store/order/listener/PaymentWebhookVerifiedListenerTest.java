package com.snidel.store.order.listener;

import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.order.entity.Order;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.payment.api.PaymentMethod;
import com.snidel.store.payment.api.PaymentStatus;
import com.snidel.store.shared.event.PaymentWebhookVerifiedEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentWebhookVerifiedListenerTest {

    @Mock
    private OrderRepository orderRepository;

    private static Order order() {
        Order order = Order.builder()
                .orderCode("SO-2026-ABCDEFGH")
                .userId(7L)
                .status(OrderStatus.PENDING)
                .paymentMethod(PaymentMethod.SEPAY)
                .paymentStatus(PaymentStatus.UNPAID)
                .subtotal(new BigDecimal("1500000"))
                .totalAmount(new BigDecimal("1500000"))
                .recipientName("Tran Binh")
                .recipientPhone("0901234567")
                .shippingAddressSnapshot("12 Le Loi")
                .build();
        order.setId(42L);
        return order;
    }

    @Test
    void fullyPaid_marksOrderPaid() {
        PaymentWebhookVerifiedListener listener = new PaymentWebhookVerifiedListener(orderRepository);
        Order order = order();
        when(orderRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(order));

        listener.onPaymentWebhookVerified(new PaymentWebhookVerifiedEvent(
                42L, "SO-2026-ABCDEFGH", 1L, new BigDecimal("1500000"), false, true));

        assertThat(order.getPaymentStatus()).isEqualTo(PaymentStatus.PAID);
        verify(orderRepository).save(order);
    }

    @Test
    void partiallyPaid_marksOrderPartiallyPaid() {
        PaymentWebhookVerifiedListener listener = new PaymentWebhookVerifiedListener(orderRepository);
        Order order = order();
        when(orderRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(order));

        listener.onPaymentWebhookVerified(new PaymentWebhookVerifiedEvent(
                42L, "SO-2026-ABCDEFGH", 1L, new BigDecimal("450000"), false, false));

        assertThat(order.getPaymentStatus()).isEqualTo(PaymentStatus.PARTIALLY_PAID);
        verify(orderRepository).save(order);
    }

    @Test
    void legacyFiveArgConstructor_defaultsToFullyPaid() {
        PaymentWebhookVerifiedListener listener = new PaymentWebhookVerifiedListener(orderRepository);
        Order order = order();
        when(orderRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(order));

        listener.onPaymentWebhookVerified(new PaymentWebhookVerifiedEvent(
                42L, "SO-2026-ABCDEFGH", 1L, new BigDecimal("1500000"), false));

        assertThat(order.getPaymentStatus()).isEqualTo(PaymentStatus.PAID);
    }

    @Test
    void missingOrder_ignored() {
        PaymentWebhookVerifiedListener listener = new PaymentWebhookVerifiedListener(orderRepository);
        when(orderRepository.findByIdForUpdate(42L)).thenReturn(Optional.empty());

        listener.onPaymentWebhookVerified(new PaymentWebhookVerifiedEvent(
                42L, "SO-2026-ABCDEFGH", 1L, new BigDecimal("1500000"), false, true));

        verify(orderRepository, never()).save(org.mockito.ArgumentMatchers.any());
    }
}
