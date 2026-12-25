package com.snidel.store.gift.listener;

import com.snidel.store.gift.entity.GiftOrder;
import com.snidel.store.gift.repository.GiftOrderRepository;
import com.snidel.store.notification.channel.NotificationChannelFactory;
import com.snidel.store.notification.domain.NotificationType;
import com.snidel.store.shared.event.OrderStatusChangedEvent;
import com.snidel.store.shared.event.PaymentWebhookVerifiedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Slf4j
@Component
@RequiredArgsConstructor
public class GiftEventListener {

    private static final long CLAIM_WINDOW_DAYS = 14;

    private final GiftOrderRepository giftOrderRepository;
    private final NotificationChannelFactory notificationChannelFactory;
    private final Clock clock;

    @EventListener
    @Transactional
    public void onPaymentWebhookVerified(PaymentWebhookVerifiedEvent event) {
        GiftOrder giftOrder = giftOrderRepository.findByOrderIdForUpdate(event.orderId()).orElse(null);
        if (giftOrder == null || !event.fullyPaid()) {
            return;
        }
        if (event.lateWebhook() || !"PENDING_PAYMENT".equals(giftOrder.getStatus())) {
            return;
        }
        Instant now = Instant.now(clock);
        giftOrder.setPaymentStatus("PAID");
        giftOrder.setStatus("PAID_PENDING_CLAIM");

        // CHỐT CHẶN 1: COALESCE(scheduled_send_at, paidAt) + 14d
        Instant base = giftOrder.getScheduledSendAt() != null && giftOrder.getScheduledSendAt().isAfter(now)
                ? giftOrder.getScheduledSendAt()
                : now;
        giftOrder.setExpiresAt(base.plus(CLAIM_WINDOW_DAYS, ChronoUnit.DAYS));
        if (giftOrder.getScheduledSendAt() == null) {
            giftOrder.setSentAt(now);
        }
        giftOrderRepository.save(giftOrder);

        if (notificationChannelFactory != null && giftOrder.getSenderUserId() != null) {
            notificationChannelFactory.dispatchAll(
                    giftOrder.getSenderUserId(),
                    null,
                    NotificationType.GIFT_PAID,
                    "Thiệp quà đã được thanh toán",
                    "Thiệp quà " + giftOrder.getGiftToken() + " đã được thanh toán thành công và đang chờ người nhận xác nhận.",
                    giftOrder.getGiftToken()
            );
        }
    }

    @EventListener
    @Transactional
    public void onOrderStatusChanged(OrderStatusChangedEvent event) {
        if (!"CANCELLED".equals(event.toStatus())) {
            return;
        }
        GiftOrder giftOrder = giftOrderRepository.findByOrderIdForUpdate(event.orderId()).orElse(null);
        if (giftOrder == null) {
            return;
        }
        if ("PENDING_PAYMENT".equals(giftOrder.getStatus())) {
            giftOrder.setStatus("EXPIRED");
            giftOrder.setPaymentStatus("EXPIRED");
            giftOrderRepository.save(giftOrder);
        }
    }
}
