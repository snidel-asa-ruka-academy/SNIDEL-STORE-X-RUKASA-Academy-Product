package com.snidel.store.loyalty.dto.request;

import jakarta.validation.constraints.Min;

public record RedeemPointsRequest(
        @Min(value = 100, message = "Cần tối thiểu 100 điểm để quy đổi.")
        int points
) {
}
