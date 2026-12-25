package com.snidel.store.lookbook.dto.request;

import jakarta.validation.constraints.NotNull;

public record UpdateLookbookVisibilityRequest(
        @NotNull(message = "Trạng thái hiển thị không được để trống.")
        Boolean isPublic
) {
}
