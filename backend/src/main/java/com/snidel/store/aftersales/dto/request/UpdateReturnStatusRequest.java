package com.snidel.store.aftersales.dto.request;

import com.snidel.store.aftersales.domain.ReturnRequestStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateReturnStatusRequest(
        @NotNull(message = "Trạng thái yêu cầu không được để trống.")
        ReturnRequestStatus status,

        @Size(max = 500, message = "Ghi chú quản trị tối đa 500 ký tự.")
        String adminNote,

        Boolean restockReturnedItem,

        Boolean processExchangeSwap,

        String refundReference
) {
    public UpdateReturnStatusRequest(ReturnRequestStatus status, String adminNote) {
        this(status, adminNote, null, null, null);
    }
}
