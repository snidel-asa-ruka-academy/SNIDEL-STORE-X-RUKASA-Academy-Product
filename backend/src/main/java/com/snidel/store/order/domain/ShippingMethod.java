package com.snidel.store.order.domain;

import com.snidel.store.shared.exception.BadRequestException;

import java.util.Locale;

public enum ShippingMethod {
    STANDARD,
    EXPRESS;

    public static ShippingMethod fromNullable(String value) {
        if (value == null || value.isBlank()) {
            return STANDARD;
        }
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BadRequestException("INVALID_SHIPPING_METHOD", "Phương thức vận chuyển không hợp lệ.", "shippingMethod");
        }
    }
}
