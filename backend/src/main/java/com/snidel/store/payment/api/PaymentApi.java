package com.snidel.store.payment.api;

import com.snidel.store.payment.api.PaymentMethod;
import com.snidel.store.payment.domain.PaymentTransactionStatus;
import com.snidel.store.payment.dto.response.PaymentStatusResponse;

import java.math.BigDecimal;
import java.time.Instant;

public interface PaymentApi {

    PaymentSessionResponse initiatePayment(Long orderId, String orderCode, PaymentMethod method, BigDecimal amount);

    PaymentSessionResponse retrySePayPayment(Long orderId, String orderCode, BigDecimal amount);

    PaymentSessionResponse initiateBalancePayment(Long orderId, String orderCode, BigDecimal remainingAmount);

    PaymentStatusResponse getGuestPaymentStatus(String orderCode);

    void markCodPaymentSucceeded(Long orderId, Instant paidAt);

    void markOrderPaymentsTerminal(Long orderId, PaymentTransactionStatus terminalStatus);

    RefundResult recordManualRefund(
            Long orderId,
            String orderCode,
            BigDecimal orderPaidAmount,
            BigDecimal refundAmount,
            String reason,
            String providerTransactionId
    );
}
