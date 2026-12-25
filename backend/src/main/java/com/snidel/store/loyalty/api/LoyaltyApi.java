package com.snidel.store.loyalty.api;

import java.math.BigDecimal;

public interface LoyaltyApi {

    BigDecimal getAvailableStoreCredit(Long userId);

    BigDecimal spendStoreCreditForOrder(Long userId, BigDecimal requestedMaxAmount, String orderCode);

    void refundStoreCreditForOrder(Long userId, BigDecimal amount, String orderCode, String note);

    void creditStoreCredit(Long userId, BigDecimal amount, String txType, String referenceCode, Long actorUserId, String note);

    int awardPointsForCompletedOrder(Long userId, String orderCode, BigDecimal totalAmount, BigDecimal shippingFee);
}
