package com.snidel.store.carrier.service;

import com.snidel.store.order.entity.Order;

public interface ShippingCarrierAdapter {

    DispatchResult dispatch(Order order);

    record DispatchResult(
            String carrier,
            String trackingCode,
            String providerOrderCode,
            String labelUrl,
            boolean sandbox,
            String message
    ) {
    }
}
