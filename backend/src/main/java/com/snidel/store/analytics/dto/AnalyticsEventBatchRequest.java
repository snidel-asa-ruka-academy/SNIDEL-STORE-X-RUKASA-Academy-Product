package com.snidel.store.analytics.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Map;

public record AnalyticsEventBatchRequest(
        @NotEmpty(message = "Danh sách sự kiện không được trống.")
        @Size(max = 20, message = "Tối đa 20 sự kiện mỗi lần gửi.")
        List<EventItem> events
) {
    public record EventItem(
            @NotBlank @Size(max = 64) String sessionId,
            @NotBlank @Size(max = 40) String eventType,
            Long productId,
            @Size(max = 32) String orderCode,
            @Size(max = 16) String platform,
            Map<String, Object> metadata
    ) {
    }
}
