package com.snidel.store.payment.strategy;

import com.snidel.store.payment.api.PaymentSessionResponse;
import com.snidel.store.payment.api.PaymentMethod;
import com.snidel.store.payment.domain.PaymentTransactionStatus;
import com.snidel.store.payment.domain.PaymentTransactionType;
import com.snidel.store.payment.entity.PaymentTransaction;
import com.snidel.store.payment.repository.PaymentTransactionRepository;
import com.snidel.store.shared.config.SePayProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class SePayPaymentStrategy implements PaymentStrategy {

    private final PaymentTransactionRepository paymentTransactionRepository;
    private final SePayProperties sePayProperties;

    @Override
    public PaymentMethod supportedMethod() {
        return PaymentMethod.SEPAY;
    }

    @Override
    public PaymentSessionResponse initiate(Long orderId, String orderCode, BigDecimal amount, int attempt) {
        return initiateInternal(
                orderId,
                orderCode,
                orderCode,
                orderCode + "-" + attempt,
                amount,
                "Thanh toan don hang " + orderCode
        );
    }

    @Override
    public PaymentSessionResponse initiateBalance(Long orderId, String orderCode, BigDecimal amount, int attempt) {
        String invoiceCode = orderCode + "-BAL";
        return initiateInternal(
                orderId,
                orderCode,
                invoiceCode,
                invoiceCode + "-" + attempt,
                amount,
                "Thanh toan phan con lai don hang " + orderCode
        );
    }

    private PaymentSessionResponse initiateInternal(
            Long orderId,
            String orderCode,
            String invoiceCode,
            String merchantRequestId,
            BigDecimal amount,
            String description
    ) {
        PaymentTransaction tx = PaymentTransaction.builder()
                .orderId(orderId)
                .orderCode(orderCode)
                .provider(PaymentMethod.SEPAY)
                .type(PaymentTransactionType.PAYMENT)
                .merchantRequestId(merchantRequestId)
                .amount(amount)
                .currency("VND")
                .status(PaymentTransactionStatus.INITIATED)
                .build();
        paymentTransactionRepository.save(tx);

        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("order_amount", amount.stripTrailingZeros().toPlainString());
        fields.put("merchant", sePayProperties.merchantId());
        fields.put("currency", "VND");
        fields.put("operation", "PURCHASE");
        fields.put("order_description", description);
        fields.put("order_invoice_number", invoiceCode);
        fields.put("payment_method", "BANK_TRANSFER");

        String signingData = fields.entrySet().stream()
                .map(e -> e.getKey() + "=" + e.getValue())
                .collect(Collectors.joining(","));
        String signature = HmacSigner.hmacSha256Base64(signingData, sePayProperties.secretKey());
        fields.put("signature", signature);

        return new PaymentSessionResponse(
                PaymentMethod.SEPAY,
                true,
                sePayProperties.checkoutUrl(),
                fields
        );
    }
}
