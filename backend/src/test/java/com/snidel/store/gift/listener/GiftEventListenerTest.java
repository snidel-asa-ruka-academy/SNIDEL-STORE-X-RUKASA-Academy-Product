package com.snidel.store.gift.listener;

import com.snidel.store.gift.entity.GiftOrder;
import com.snidel.store.gift.repository.GiftOrderRepository;
import com.snidel.store.notification.channel.NotificationChannelFactory;
import com.snidel.store.notification.domain.NotificationType;
import com.snidel.store.shared.event.OrderStatusChangedEvent;
import com.snidel.store.shared.event.PaymentWebhookVerifiedEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GiftEventListenerTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final long ORDER_ID = 500L;
    private static final String TOKEN = "gift_0123456789abcdef";

    @Mock
    private GiftOrderRepository giftOrderRepository;
    @Mock
    private NotificationChannelFactory notificationChannelFactory;

    private GiftEventListener listener;

    @BeforeEach
    void setUp() {
        listener = new GiftEventListener(
                giftOrderRepository, notificationChannelFactory, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static GiftOrder giftOrder() {
        GiftOrder order = GiftOrder.builder()
                .giftToken(TOKEN)
                .senderUserId(7L)
                .senderName("Nguyen An")
                .recipientName("Tran Binh")
                .productId(1L)
                .status("PENDING_PAYMENT")
                .paymentStatus("UNPAID")
                .orderId(ORDER_ID)
                .build();
        order.setId(100L);
        return order;
    }

    private static PaymentWebhookVerifiedEvent paidEvent(boolean fullyPaid) {
        return new PaymentWebhookVerifiedEvent(ORDER_ID, "SO-2026-ABCDEFGH", 1L, new BigDecimal("1500000"), false, fullyPaid);
    }

    private static PaymentWebhookVerifiedEvent latePaidEvent() {
        return new PaymentWebhookVerifiedEvent(ORDER_ID, "SO-2026-ABCDEFGH", 1L, new BigDecimal("1500000"), true, true);
    }

    @Test
    void onPaymentWebhookVerified_noSchedule_setsPaidPendingClaimExpiresPlus14DaysAndSentAtNow() {
        GiftOrder order = giftOrder();
        when(giftOrderRepository.findByOrderIdForUpdate(ORDER_ID)).thenReturn(Optional.of(order));

        listener.onPaymentWebhookVerified(paidEvent(true));

        assertThat(order.getPaymentStatus()).isEqualTo("PAID");
        assertThat(order.getStatus()).isEqualTo("PAID_PENDING_CLAIM");
        assertThat(order.getExpiresAt()).isEqualTo(NOW.plus(14, ChronoUnit.DAYS));
        assertThat(order.getSentAt()).isEqualTo(NOW);
        verify(giftOrderRepository).save(order);
        verify(notificationChannelFactory).dispatchAll(
                eq(7L), isNull(), eq(NotificationType.GIFT_PAID), anyString(), anyString(), eq(TOKEN));
    }

    @Test
    void onPaymentWebhookVerified_futureSchedule_usesScheduledSendAtPlus14DaysAndKeepsSentAtNull() {
        GiftOrder order = giftOrder();
        Instant scheduled = NOW.plus(3, ChronoUnit.DAYS);
        order.setScheduledSendAt(scheduled);
        when(giftOrderRepository.findByOrderIdForUpdate(ORDER_ID)).thenReturn(Optional.of(order));

        listener.onPaymentWebhookVerified(paidEvent(true));

        assertThat(order.getStatus()).isEqualTo("PAID_PENDING_CLAIM");
        assertThat(order.getExpiresAt()).isEqualTo(scheduled.plus(14, ChronoUnit.DAYS));
        assertThat(order.getSentAt()).isNull();
        verify(giftOrderRepository).save(order);
    }

    @Test
    void onPaymentWebhookVerified_partialPayment_doesNotMarkGiftPaid() {
        GiftOrder order = giftOrder();
        when(giftOrderRepository.findByOrderIdForUpdate(ORDER_ID)).thenReturn(Optional.of(order));

        listener.onPaymentWebhookVerified(paidEvent(false));

        assertThat(order.getStatus()).isEqualTo("PENDING_PAYMENT");
        assertThat(order.getPaymentStatus()).isEqualTo("UNPAID");
        assertThat(order.getExpiresAt()).isNull();
        verify(giftOrderRepository, never()).save(any());
        verifyNoInteractions(notificationChannelFactory);
    }

    @Test
    void onPaymentWebhookVerified_lateWebhook_ignored() {
        GiftOrder order = giftOrder();
        order.setStatus("EXPIRED");
        order.setPaymentStatus("EXPIRED");
        when(giftOrderRepository.findByOrderIdForUpdate(ORDER_ID)).thenReturn(Optional.of(order));

        listener.onPaymentWebhookVerified(latePaidEvent());

        assertThat(order.getStatus()).isEqualTo("EXPIRED");
        assertThat(order.getPaymentStatus()).isEqualTo("EXPIRED");
        verify(giftOrderRepository, never()).save(any());
        verifyNoInteractions(notificationChannelFactory);
    }

    @Test
    void onPaymentWebhookVerified_alreadyExpiredGift_ignored() {
        GiftOrder order = giftOrder();
        order.setStatus("EXPIRED");
        order.setPaymentStatus("EXPIRED");
        when(giftOrderRepository.findByOrderIdForUpdate(ORDER_ID)).thenReturn(Optional.of(order));

        listener.onPaymentWebhookVerified(paidEvent(true));

        assertThat(order.getStatus()).isEqualTo("EXPIRED");
        verify(giftOrderRepository, never()).save(any());
        verifyNoInteractions(notificationChannelFactory);
    }

    @Test
    void onPaymentWebhookVerified_nonGiftOrder_ignored() {
        when(giftOrderRepository.findByOrderIdForUpdate(ORDER_ID)).thenReturn(Optional.empty());

        listener.onPaymentWebhookVerified(paidEvent(true));

        verify(giftOrderRepository, never()).save(any());
        verifyNoInteractions(notificationChannelFactory);
    }

    @Test
    void onOrderStatusChanged_cancelled_expiresPendingPaymentGift() {
        GiftOrder order = giftOrder();
        when(giftOrderRepository.findByOrderIdForUpdate(ORDER_ID)).thenReturn(Optional.of(order));

        listener.onOrderStatusChanged(new OrderStatusChangedEvent(
                ORDER_ID, "SO-2026-ABCDEFGH", 7L, null, "PENDING", "CANCELLED", "PAYMENT_TIMEOUT"));

        assertThat(order.getStatus()).isEqualTo("EXPIRED");
        assertThat(order.getPaymentStatus()).isEqualTo("EXPIRED");
        verify(giftOrderRepository).save(order);
    }

    @Test
    void onOrderStatusChanged_cancelled_paidGiftNotExpired() {
        GiftOrder order = giftOrder();
        order.setStatus("PAID_PENDING_CLAIM");
        order.setPaymentStatus("PAID");
        when(giftOrderRepository.findByOrderIdForUpdate(ORDER_ID)).thenReturn(Optional.of(order));

        listener.onOrderStatusChanged(new OrderStatusChangedEvent(
                ORDER_ID, "SO-2026-ABCDEFGH", 7L, null, "CONFIRMED", "CANCELLED", "ADMIN_CANCEL"));

        assertThat(order.getStatus()).isEqualTo("PAID_PENDING_CLAIM");
        verify(giftOrderRepository, never()).save(any());
    }

    @Test
    void onOrderStatusChanged_otherStatus_ignored() {
        listener.onOrderStatusChanged(new OrderStatusChangedEvent(
                ORDER_ID, "SO-2026-ABCDEFGH", 7L, null, "PENDING", "CONFIRMED", "PAID"));

        verifyNoInteractions(giftOrderRepository);
    }
}
