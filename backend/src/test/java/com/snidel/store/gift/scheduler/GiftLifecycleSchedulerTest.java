package com.snidel.store.gift.scheduler;

import com.snidel.store.gift.entity.GiftOrder;
import com.snidel.store.gift.repository.GiftOrderRepository;
import com.snidel.store.notification.channel.NotificationChannelFactory;
import com.snidel.store.notification.domain.NotificationType;
import com.snidel.store.order.domain.ActorType;
import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.order.entity.Order;
import com.snidel.store.order.entity.OrderStatusHistory;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.order.repository.OrderStatusHistoryRepository;
import com.snidel.store.payment.api.PaymentMethod;
import com.snidel.store.payment.api.PaymentStatus;
import com.snidel.store.shared.event.OrderStatusChangedEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GiftLifecycleSchedulerTest {

    private static final Instant NOW = Instant.parse("2026-12-20T10:00:00Z");
    private static final long ORDER_ID = 500L;
    private static final String TOKEN = "gift_0123456789abcdef";

    @Mock
    private GiftOrderRepository giftOrderRepository;
    @Mock
    private OrderRepository orderRepository;
    @Mock
    private OrderStatusHistoryRepository orderStatusHistoryRepository;
    @Mock
    private NotificationChannelFactory notificationChannelFactory;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    private GiftLifecycleScheduler scheduler;

    @BeforeEach
    void setUp() {
        scheduler = new GiftLifecycleScheduler(
                giftOrderRepository,
                orderRepository,
                orderStatusHistoryRepository,
                notificationChannelFactory,
                eventPublisher,
                Clock.fixed(NOW, ZoneOffset.UTC)
        );
    }

    private static GiftOrder paidGift() {
        GiftOrder order = GiftOrder.builder()
                .giftToken(TOKEN)
                .senderUserId(7L)
                .senderName("Nguyen An")
                .recipientName("Tran Binh")
                .productId(1L)
                .status("PAID_PENDING_CLAIM")
                .paymentStatus("PAID")
                .orderId(ORDER_ID)
                .expiresAt(NOW.minusSeconds(60))
                .build();
        order.setId(100L);
        return order;
    }

    private static Order shadowOrder() {
        Order order = Order.builder()
                .orderCode("SO-2026-ABCDEFGH")
                .userId(7L)
                .status(OrderStatus.PENDING)
                .paymentMethod(PaymentMethod.SEPAY)
                .paymentStatus(PaymentStatus.PAID)
                .subtotal(new BigDecimal("1500000"))
                .totalAmount(new BigDecimal("1500000"))
                .recipientName("Tran Binh")
                .recipientPhone("PENDING_CLAIM")
                .shippingAddressSnapshot("Chờ người nhận nhập địa chỉ")
                .orderType("GIFT")
                .build();
        order.setId(ORDER_ID);
        return order;
    }

    @Test
    void expireOverdueGifts_marksExpiredCancelsShadowOrderAndNotifiesRefund() {
        GiftOrder candidate = paidGift();
        GiftOrder locked = paidGift();
        Order shadow = shadowOrder();
        when(giftOrderRepository.findByStatusAndExpiresAtBefore("PAID_PENDING_CLAIM", NOW))
                .thenReturn(List.of(candidate));
        when(giftOrderRepository.findByGiftTokenForUpdate(TOKEN)).thenReturn(Optional.of(locked));
        when(orderRepository.findByIdForUpdate(ORDER_ID)).thenReturn(Optional.of(shadow));
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));
        when(giftOrderRepository.save(any(GiftOrder.class))).thenAnswer(inv -> inv.getArgument(0));

        scheduler.expireOverdueGifts();

        assertThat(locked.getStatus()).isEqualTo("EXPIRED");
        verify(giftOrderRepository).save(locked);

        assertThat(shadow.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(shadow.getCancelReason()).isEqualTo("GIFT_EXPIRED");
        assertThat(shadow.getCancelledBy()).isEqualTo(ActorType.SYSTEM);
        verify(orderRepository).save(shadow);

        ArgumentCaptor<OrderStatusHistory> historyCaptor = ArgumentCaptor.forClass(OrderStatusHistory.class);
        verify(orderStatusHistoryRepository).save(historyCaptor.capture());
        OrderStatusHistory history = historyCaptor.getValue();
        assertThat(history.getOrderId()).isEqualTo(ORDER_ID);
        assertThat(history.getFromStatus()).isEqualTo(OrderStatus.PENDING);
        assertThat(history.getToStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(history.getActorType()).isEqualTo(ActorType.SYSTEM);
        assertThat(history.getReason()).isEqualTo("GIFT_EXPIRED");

        ArgumentCaptor<OrderStatusChangedEvent> eventCaptor = ArgumentCaptor.forClass(OrderStatusChangedEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        assertThat(eventCaptor.getValue().toStatus()).isEqualTo("CANCELLED");
        assertThat(eventCaptor.getValue().reason()).isEqualTo("GIFT_EXPIRED");

        verify(notificationChannelFactory).dispatchAll(
                eq(7L), isNull(), eq(NotificationType.GIFT_EXPIRED_REFUND_NEEDED),
                anyString(), anyString(), eq(TOKEN));
    }

    @Test
    void expireOverdueGifts_alreadyClaimedOrExpiredInLock_skips() {
        GiftOrder candidate = paidGift();
        GiftOrder locked = paidGift();
        locked.setStatus("CLAIMED");
        when(giftOrderRepository.findByStatusAndExpiresAtBefore("PAID_PENDING_CLAIM", NOW))
                .thenReturn(List.of(candidate));
        when(giftOrderRepository.findByGiftTokenForUpdate(TOKEN)).thenReturn(Optional.of(locked));

        scheduler.expireOverdueGifts();

        verify(giftOrderRepository, never()).save(any());
        verify(orderRepository, never()).save(any());
        verify(notificationChannelFactory, never()).dispatchAll(any(), any(), any(), any(), any(), any());
    }

    @Test
    void expireOverdueGifts_emptyList_noop() {
        when(giftOrderRepository.findByStatusAndExpiresAtBefore("PAID_PENDING_CLAIM", NOW))
                .thenReturn(List.of());

        scheduler.expireOverdueGifts();

        verify(orderRepository, never()).findByIdForUpdate(any());
    }

    @Test
    void releaseScheduledGifts_marksSentAtAndNotifiesSender() {
        GiftOrder due = paidGift();
        due.setScheduledSendAt(NOW.minusSeconds(30));
        when(giftOrderRepository
                .findByStatusAndPaymentStatusAndScheduledSendAtLessThanEqualAndSentAtIsNull(
                        "PAID_PENDING_CLAIM", "PAID", NOW))
                .thenReturn(List.of(due));
        when(giftOrderRepository.save(any(GiftOrder.class))).thenAnswer(inv -> inv.getArgument(0));

        scheduler.releaseScheduledGifts();

        assertThat(due.getSentAt()).isEqualTo(NOW);
        verify(giftOrderRepository).save(due);
        verify(notificationChannelFactory).dispatchAll(
                eq(7L), isNull(), eq(NotificationType.GIFT_PAID), anyString(), anyString(), eq(TOKEN));
    }
}
