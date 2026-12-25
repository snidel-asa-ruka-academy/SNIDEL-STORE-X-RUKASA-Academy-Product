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
import com.snidel.store.shared.event.OrderStatusChangedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class GiftLifecycleScheduler {

    private final GiftOrderRepository giftOrderRepository;
    private final OrderRepository orderRepository;
    private final OrderStatusHistoryRepository orderStatusHistoryRepository;
    private final NotificationChannelFactory notificationChannelFactory;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    @Scheduled(fixedDelay = 300000)
    @Transactional
    public void releaseScheduledGifts() {
        Instant now = Instant.now(clock);
        List<GiftOrder> due = giftOrderRepository
                .findByStatusAndPaymentStatusAndScheduledSendAtLessThanEqualAndSentAtIsNull(
                        "PAID_PENDING_CLAIM", "PAID", now);
        if (due == null) {
            return;
        }
        for (GiftOrder giftOrder : due) {
            try {
                giftOrder.setSentAt(now);
                giftOrderRepository.save(giftOrder);
                notifySender(giftOrder, NotificationType.GIFT_PAID,
                        "Thiệp quà đã được gửi",
                        "Thiệp quà " + giftOrder.getGiftToken() + " đã đến thời điểm gửi tới người nhận.");
            } catch (Exception ex) {
                log.warn("Không thể gửi thiệp quà theo lịch giftId={}: {}", giftOrder.getId(), ex.getMessage());
            }
        }
    }

    @Scheduled(fixedDelay = 300000)
    @Transactional
    public void expireOverdueGifts() {
        Instant now = Instant.now(clock);
        List<GiftOrder> overdue = giftOrderRepository.findByStatusAndExpiresAtBefore("PAID_PENDING_CLAIM", now);
        if (overdue == null) {
            return;
        }
        for (GiftOrder candidate : overdue) {
            try {
                GiftOrder giftOrder = giftOrderRepository.findByGiftTokenForUpdate(candidate.getGiftToken())
                        .orElse(null);
                if (giftOrder == null || !"PAID_PENDING_CLAIM".equals(giftOrder.getStatus())) {
                    continue;
                }
                giftOrder.setStatus("EXPIRED");
                giftOrderRepository.save(giftOrder);

                if (giftOrder.getOrderId() != null) {
                    Order order = orderRepository.findByIdForUpdate(giftOrder.getOrderId()).orElse(null);
                    if (order != null && order.getStatus() != OrderStatus.CANCELLED) {
                        OrderStatus previous = order.getStatus();
                        order.setStatus(OrderStatus.CANCELLED);
                        order.setCancelReason("GIFT_EXPIRED");
                        order.setCancelledBy(ActorType.SYSTEM);
                        orderRepository.save(order);

                        orderStatusHistoryRepository.save(OrderStatusHistory.builder()
                                .orderId(order.getId())
                                .fromStatus(previous)
                                .toStatus(OrderStatus.CANCELLED)
                                .actorType(ActorType.SYSTEM)
                                .actorUserId(null)
                                .reason("GIFT_EXPIRED")
                                .build());

                        eventPublisher.publishEvent(new OrderStatusChangedEvent(
                                order.getId(),
                                order.getOrderCode(),
                                order.getUserId(),
                                order.getGuestEmail(),
                                previous.name(),
                                OrderStatus.CANCELLED.name(),
                                "GIFT_EXPIRED"
                        ));
                    }
                }

                notifySender(giftOrder, NotificationType.GIFT_EXPIRED_REFUND_NEEDED,
                        "Thiệp quà đã hết hạn",
                        "Thiệp quà " + giftOrder.getGiftToken() + " đã hết hạn nhận, cần hoàn tiền cho người gửi.");
            } catch (Exception ex) {
                log.warn("Không thể hết hạn thiệp quà giftId={}: {}", candidate.getId(), ex.getMessage());
            }
        }
    }

    private void notifySender(GiftOrder giftOrder, NotificationType type, String title, String body) {
        if (notificationChannelFactory == null || giftOrder.getSenderUserId() == null) {
            return;
        }
        notificationChannelFactory.dispatchAll(
                giftOrder.getSenderUserId(),
                null,
                type,
                title,
                body,
                giftOrder.getGiftToken()
        );
    }
}
