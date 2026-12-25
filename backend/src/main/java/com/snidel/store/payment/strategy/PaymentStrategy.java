package com.snidel.store.payment.strategy;

import com.snidel.store.payment.api.PaymentSessionResponse;
import com.snidel.store.payment.api.PaymentMethod;

import java.math.BigDecimal;

public interface PaymentStrategy {

    PaymentMethod supportedMethod();

    PaymentSessionResponse initiate(Long orderId, String orderCode, BigDecimal amount, int attempt);

    default PaymentSessionResponse initiateBalance(Long orderId, String orderCode, BigDecimal amount, int attempt) {
        throw new UnsupportedOperationException("Balance payment is not supported by " + supportedMethod());
    }
}
