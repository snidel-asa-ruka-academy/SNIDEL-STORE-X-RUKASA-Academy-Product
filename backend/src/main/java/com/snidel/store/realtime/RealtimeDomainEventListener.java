package com.snidel.store.realtime;

import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.shared.event.GiftClaimedEvent;
import com.snidel.store.shared.event.OrderPlacedEvent;
import com.snidel.store.shared.event.OrderStatusChangedEvent;
import com.snidel.store.shared.event.PaymentWebhookVerifiedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class RealtimeDomainEventListener {

    private final RealtimeEventHub eventHub;
    private final OrderRepository orderRepository;
    private final Clock clock;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onPaymentWebhookVerified(PaymentWebhookVerifiedEvent event) {
        Instant now = Instant.now(clock);
        String paymentStatus = event.fullyPaid() ? "PAID" : "PARTIALLY_PAID";
        String orderStatus = orderRepository.findById(event.orderId())
                .map(order -> order.getStatus().name())
                .orElse(null);

        Map<String, Object> paymentPayload = new LinkedHashMap<>();
        paymentPayload.put("orderCode", event.orderCode());
        paymentPayload.put("paymentStatus", paymentStatus);
        paymentPayload.put("orderStatus", orderStatus);
        paymentPayload.put("amount", event.amount());
        paymentPayload.put("fullyPaid", event.fullyPaid());
        paymentPayload.put("updatedAt", now);
        eventHub.sendOrderEvent(event.orderCode(), "payment_update", paymentPayload);

        publishAdminNotification(
                "PAYMENT_PAID",
                event.orderCode(),
                event.orderCode(),
                "Thanh toán thành công " + event.orderCode(),
                "Đơn hàng " + event.orderCode() + " vừa nhận thanh toán " + event.amount().toPlainString() + " VND.",
                now
        );
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onOrderPlaced(OrderPlacedEvent event) {
        Instant now = Instant.now(clock);
        publishAdminNotification(
                "NEW_ORDER",
                event.orderCode(),
                event.orderCode(),
                "Đơn hàng mới " + event.orderCode(),
                "Khách vừa đặt đơn hàng " + event.orderCode() + " trị giá " + event.totalAmount().toPlainString()
                        + " VND (" + event.paymentMethod() + ").",
                now
        );
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onOrderStatusChanged(OrderStatusChangedEvent event) {
        Instant now = Instant.now(clock);
        String paymentStatus = orderRepository.findById(event.orderId())
                .map(order -> order.getPaymentStatus().name())
                .orElse(null);

        Map<String, Object> orderPayload = new LinkedHashMap<>();
        orderPayload.put("orderCode", event.orderCode());
        orderPayload.put("orderStatus", event.toStatus());
        orderPayload.put("paymentStatus", paymentStatus);
        orderPayload.put("updatedAt", now);
        eventHub.sendOrderEvent(event.orderCode(), "order_update", orderPayload);

        publishAdminNotification(
                "ORDER_UPDATED",
                event.orderCode(),
                event.orderCode(),
                "Cập nhật đơn hàng " + event.orderCode(),
                "Đơn hàng " + event.orderCode() + " chuyển sang trạng thái " + event.toStatus() + ".",
                now
        );
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onGiftClaimed(GiftClaimedEvent event) {
        Instant now = Instant.now(clock);
        publishAdminNotification(
                "GIFT_CLAIMED",
                event.orderCode(),
                event.giftToken(),
                "Quà tặng đã được nhận",
                "Người nhận " + event.recipientName() + " đã xác nhận thiệp quà " + event.giftToken() + ".",
                now
        );
    }

    private void publishAdminNotification(
            String type,
            String orderCode,
            String referenceCode,
            String title,
            String message,
            Instant timestamp
    ) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", type);
        payload.put("orderCode", orderCode);
        payload.put("referenceCode", referenceCode);
        payload.put("title", title);
        payload.put("message", message);
        payload.put("timestamp", timestamp);
        eventHub.sendAdminEvent("admin_notification", payload);
    }
}
