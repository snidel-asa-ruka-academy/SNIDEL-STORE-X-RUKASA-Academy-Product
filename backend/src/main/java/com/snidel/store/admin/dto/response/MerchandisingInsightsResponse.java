package com.snidel.store.admin.dto.response;

import java.util.List;

public record MerchandisingInsightsResponse(
        List<FitAlertResponse> fitAlerts,
        List<RestockPriorityResponse> restockPriority
) {
    public MerchandisingInsightsResponse {
        fitAlerts = fitAlerts == null ? List.of() : List.copyOf(fitAlerts);
        restockPriority = restockPriority == null ? List.of() : List.copyOf(restockPriority);
    }
}
