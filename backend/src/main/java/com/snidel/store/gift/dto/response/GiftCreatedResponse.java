package com.snidel.store.gift.dto.response;

import com.snidel.store.payment.api.PaymentSessionResponse;

import java.math.BigDecimal;
import java.time.Instant;

public record GiftCreatedResponse(
        String giftToken,
        String status,
        String productName,
        String recipientName,
        Instant createdAt,
        String cardTheme,
        String paymentStatus,
        String orderCode,
        BigDecimal amountSnapshot,
        Instant scheduledSendAt,
        Instant expiresAt,
        PaymentSessionResponse paymentSession
) {
    public GiftCreatedResponse(
            String giftToken,
            String status,
            String productName,
            String recipientName,
            Instant createdAt
    ) {
        this(giftToken, status, productName, recipientName, createdAt,
                "1023", "UNPAID", null, null, null, null, null);
    }
}
