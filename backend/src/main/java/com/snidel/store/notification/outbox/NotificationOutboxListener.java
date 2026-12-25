package com.snidel.store.notification.outbox;

import com.snidel.store.shared.event.OrderPlacedEvent;
import com.snidel.store.shared.event.OrderStatusChangedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Enqueues email/notification records AFTER_COMMIT so checkout latency is never blocked by SMTP.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationOutboxListener {

    private final NotificationOutboxService outboxService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onOrderPlaced(OrderPlacedEvent event) {
        if (event == null || event.orderCode() == null) {
            return;
        }
        try {
            String subject = "[SNIDEL x ASA & RUKA] Xác nhận đơn hàng " + event.orderCode();
            String payload = "Đơn hàng " + event.orderCode()
                    + " đã được tạo thành công. Tổng thanh toán: " + event.totalAmount()
                    + "₫ (" + event.paymentMethod() + ").";
            outboxService.enqueue("ORDER_PLACED", event.recipientEmail(), event.userId(), subject, payload);
        } catch (RuntimeException ex) {
            log.warn("Không ghi được outbox cho ORDER_PLACED {}: {}", event.orderCode(), ex.getMessage());
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onOrderStatusChanged(OrderStatusChangedEvent event) {
        if (event == null || event.orderCode() == null) {
            return;
        }
        try {
            String subject = "[SNIDEL x ASA & RUKA] Cập nhật đơn " + event.orderCode() + ": " + event.toStatus();
            String payload = "Đơn hàng " + event.orderCode()
                    + " chuyển trạng thái từ " + event.fromStatus() + " sang " + event.toStatus()
                    + (event.reason() != null && !event.reason().isBlank() ? ". Lý do: " + event.reason() : ".");
            outboxService.enqueue("ORDER_STATUS_CHANGED", event.recipientEmail(), event.userId(), subject, payload);
        } catch (RuntimeException ex) {
            log.warn("Không ghi được outbox cho ORDER_STATUS_CHANGED {}: {}", event.orderCode(), ex.getMessage());
        }
    }
}
