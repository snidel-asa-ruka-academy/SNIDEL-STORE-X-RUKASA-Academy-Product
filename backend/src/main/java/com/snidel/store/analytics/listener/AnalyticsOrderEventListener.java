package com.snidel.store.analytics.listener;

import com.snidel.store.analytics.service.AnalyticsService;
import com.snidel.store.shared.event.OrderStatusChangedEvent;
import com.snidel.store.shared.event.PaymentWebhookVerifiedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AnalyticsOrderEventListener {

    private final AnalyticsService analyticsService;

    @EventListener
    public void onPaymentVerified(PaymentWebhookVerifiedEvent event) {
        if (event.fullyPaid() && !event.lateWebhook()) {
            analyticsService.recordServerOrderPaid(null, null, event.orderCode());
        }
    }

    @EventListener
    public void onOrderCompleted(OrderStatusChangedEvent event) {
        if ("COMPLETED".equals(event.toStatus())) {
            analyticsService.recordServerOrderPaid(null, event.userId(), event.orderCode());
        }
    }
}
