package com.snidel.store.shared.event;

import java.math.BigDecimal;

public record PaymentWebhookVerifiedEvent(
        Long orderId,
        String orderCode,
        Long paymentTransactionId,
        BigDecimal amount,
        boolean lateWebhook,
        boolean fullyPaid
) {
    public PaymentWebhookVerifiedEvent(
            Long orderId,
            String orderCode,
            Long paymentTransactionId,
            BigDecimal amount,
            boolean lateWebhook
    ) {
        this(orderId, orderCode, paymentTransactionId, amount, lateWebhook, true);
    }
}
