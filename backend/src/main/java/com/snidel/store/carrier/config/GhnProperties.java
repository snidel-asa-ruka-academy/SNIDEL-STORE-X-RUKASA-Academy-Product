package com.snidel.store.carrier.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.carrier.ghn")
public record GhnProperties(
        String token,
        String shopId,
        String apiUrl,
        String webhookSecret
) {
    public boolean isConfigured() {
        return token != null && !token.isBlank() && shopId != null && !shopId.isBlank();
    }

    public boolean hasWebhookSecret() {
        return webhookSecret != null && !webhookSecret.isBlank();
    }
}
