package com.snidel.store.catalog.dto.request;

import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.domain.EditLabel;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record UpsertProductRequest(
        @NotNull(message = "Danh mục không được để trống.")
        Long categoryId,

        @NotBlank(message = "Tên sản phẩm không được để trống.")
        @Size(max = 200, message = "Tên sản phẩm tối đa 200 ký tự.")
        String name,

        @NotBlank(message = "Slug sản phẩm không được để trống.")
        @Size(max = 190, message = "Slug sản phẩm tối đa 190 ký tự.")
        String slug,

        @Pattern(regexp = "^(1023|1201)$", message = "Mã bộ sưu tập chỉ hỗ trợ 1023 hoặc 1201.")
        String editionCode,

        EditLabel editLabel,

        String description,

        String stylingNote,

        @NotNull(message = "Giá cơ sở không được để trống.")
        @DecimalMin(value = "0", message = "Giá cơ sở phải lớn hơn hoặc bằng 0.")
        BigDecimal basePrice,

        CatalogStatus status,

        Boolean isPreorder,

        java.time.Instant preorderReleaseAt,

        Integer preorderDepositPercent
) {
    public UpsertProductRequest(
            Long categoryId,
            String name,
            String slug,
            String editionCode,
            EditLabel editLabel,
            String description,
            String stylingNote,
            BigDecimal basePrice,
            CatalogStatus status
    ) {
        this(categoryId, name, slug, editionCode, editLabel, description, stylingNote, basePrice,
                status, null, null, null);
    }
}
