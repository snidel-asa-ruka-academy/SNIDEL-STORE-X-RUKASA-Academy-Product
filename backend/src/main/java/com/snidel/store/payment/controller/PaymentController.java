package com.snidel.store.payment.controller;

import com.snidel.store.payment.dto.response.PaymentStatusResponse;
import com.snidel.store.payment.service.PaymentService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/payments")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentService paymentService;

    @PostMapping("/sepay/webhook")
    public Map<String, Boolean> handleSePayWebhook(
            @RequestBody String rawBody,
            @RequestHeader(value = "X-SePay-Signature", required = false) String signature,
            @RequestHeader(value = "X-SePay-Timestamp", required = false) String timestamp,
            @RequestHeader(value = "X-Secret-Key", required = false) String xSecretKey
    ) {
        try {
            return paymentService.handleSePayWebhook(rawBody, signature, timestamp, xSecretKey);
        } catch (DataIntegrityViolationException ex) {
            return Map.of("success", true);
        }
    }

    @GetMapping("/{orderCode}/status")
    public PaymentStatusResponse getPaymentStatus(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String orderCode
    ) {
        return paymentService.getPaymentStatus(jwt.getSubject(), orderCode);
    }
}
