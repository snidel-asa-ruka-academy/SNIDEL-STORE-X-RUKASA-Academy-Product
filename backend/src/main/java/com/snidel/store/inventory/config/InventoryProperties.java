package com.snidel.store.inventory.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.inventory")
public record InventoryProperties(long reservationTtlMinutes) {
    public InventoryProperties {
        if (reservationTtlMinutes <= 0) {
            reservationTtlMinutes = 15;
        }
    }
}
