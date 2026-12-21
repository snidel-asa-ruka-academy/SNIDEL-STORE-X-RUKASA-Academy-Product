package com.snidel.store.shared.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "app.staff-jwt")
public record StaffJwtProperties(
        @NotBlank(message = "app.staff-jwt.secret (STAFF_JWT_SECRET) is required")
        @Size(min = 32, message = "app.staff-jwt.secret must be at least 32 characters")
        String secret,
        long expirationHours
) {
    public StaffJwtProperties {
        if (expirationHours <= 0) {
            expirationHours = 12;
        }
    }
}
