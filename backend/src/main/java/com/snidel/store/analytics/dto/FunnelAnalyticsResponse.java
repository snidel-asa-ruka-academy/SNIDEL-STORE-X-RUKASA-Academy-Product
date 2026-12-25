package com.snidel.store.analytics.dto;

import java.math.BigDecimal;
import java.util.List;

public record FunnelAnalyticsResponse(
        int days,
        SegmentStats aiAssisted,
        SegmentStats baseline,
        List<ToolBreakdown> toolBreakdown
) {
    public record SegmentStats(
            long sessionsCount,
            long addToCartSessions,
            long checkoutSessions,
            long paidSessions,
            double addToCartRate,
            double checkoutRate,
            double paidConversionRate,
            BigDecimal attributedRevenue
    ) {
    }

    public record ToolBreakdown(
            String toolEvent,
            long sessionsCount,
            long paidSessions,
            double paidConversionRate
    ) {
    }
}
