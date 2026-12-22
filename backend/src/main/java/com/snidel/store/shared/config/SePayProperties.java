package com.snidel.store.shared.config;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "app.sepay")
public record SePayProperties(
        @NotBlank(message = "app.sepay.merchant-id is required") String merchantId,
        @NotBlank(message = "app.sepay.secret-key (SEPAY_SECRET_KEY) is required") String secretKey,
        @NotBlank(message = "app.sepay.checkout-url is required") String checkoutUrl,
        long webhookToleranceSeconds,
        long checkoutTtlMinutes,
        String apiBaseUrl
) {
    @ConstructorBinding
    public SePayProperties {
        if (merchantId == null || merchantId.isBlank()) {
            merchantId = "snidel_sandbox_merchant";
        }
        if (checkoutUrl == null || checkoutUrl.isBlank()) {
            checkoutUrl = "https://pay-sandbox.sepay.vn/v1/checkout/init";
        }
        if (webhookToleranceSeconds <= 0) {
            webhookToleranceSeconds = 300;
        }
        if (checkoutTtlMinutes <= 0) {
            checkoutTtlMinutes = 30;
        }
    }

    public SePayProperties(String merchantId, String secretKey, String checkoutUrl,
                           long webhookToleranceSeconds, long checkoutTtlMinutes) {
        this(merchantId, secretKey, checkoutUrl, webhookToleranceSeconds, checkoutTtlMinutes, null);
    }

    public String resolvedApiBaseUrl() {
        if (apiBaseUrl != null && !apiBaseUrl.isBlank()) {
            String trimmed = apiBaseUrl.trim();
            while (trimmed.endsWith("/")) {
                trimmed = trimmed.substring(0, trimmed.length() - 1);
            }
            return trimmed;
        }
        if (checkoutUrl != null && checkoutUrl.contains("sandbox")) {
            return "https://pgapi-sandbox.sepay.vn";
        }
        return "https://pgapi.sepay.vn";
    }
}
