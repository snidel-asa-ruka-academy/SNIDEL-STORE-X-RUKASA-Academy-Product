package com.snidel.store.aftersales.dto.request;

import com.snidel.store.aftersales.domain.ReturnRequestStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record UpdateReturnStatusRequest(
        @NotNull(message = "Trạng thái yêu cầu không được để trống.")
        ReturnRequestStatus status,

        @Size(max = 500, message = "Ghi chú quản trị tối đa 500 ký tự.")
        String adminNote,

        Boolean restockReturnedItem,

        Boolean processExchangeSwap,

        String refundReference,

        String refundMode,

        BigDecimal refundAmount
) {
    public UpdateReturnStatusRequest(ReturnRequestStatus status, String adminNote) {
        this(status, adminNote, null, null, null, null, null);
    }

    public UpdateReturnStatusRequest(
            ReturnRequestStatus status,
            String adminNote,
            Boolean restockReturnedItem,
            Boolean processExchangeSwap,
            String refundReference
    ) {
        this(status, adminNote, restockReturnedItem, processExchangeSwap, refundReference, null, null);
    }
}
