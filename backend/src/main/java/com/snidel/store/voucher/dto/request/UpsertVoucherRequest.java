package com.snidel.store.voucher.dto.request;

import com.snidel.store.voucher.domain.DiscountType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;

public record UpsertVoucherRequest(
        @NotBlank(message = "Mã giảm giá không được để trống.")
        @Size(max = 50, message = "Mã giảm giá tối đa 50 ký tự.")
        @Pattern(regexp = "^[A-Za-z0-9_-]{2,50}$", message = "Mã giảm giá chỉ gồm chữ, số, gạch ngang hoặc gạch dưới.")
        String code,

        @NotBlank(message = "Tiêu đề không được để trống.")
        @Size(max = 150, message = "Tiêu đề tối đa 150 ký tự.")
        String title,

        @Size(max = 500, message = "Mô tả tối đa 500 ký tự.")
        String description,

        @NotNull(message = "Loại giảm giá không được để trống.")
        DiscountType discountType,

        @NotNull(message = "Giá trị giảm giá không được để trống.")
        @DecimalMin(value = "0", message = "Giá trị giảm giá phải lớn hơn hoặc bằng 0.")
        BigDecimal discountValue,

        @DecimalMin(value = "0", message = "Giảm tối đa phải lớn hơn hoặc bằng 0.")
        BigDecimal maxDiscount,

        @DecimalMin(value = "0", message = "Giá trị đơn tối thiểu phải lớn hơn hoặc bằng 0.")
        BigDecimal minOrderAmount,

        @Min(value = 1, message = "Giới hạn lượt dùng phải lớn hơn hoặc bằng 1.")
        Integer usageLimit,

        @Min(value = 1, message = "Giới hạn mỗi người dùng phải lớn hơn hoặc bằng 1.")
        Integer perUserLimit,

        Boolean firstOrderOnly,

        Instant startsAt,

        Instant expiresAt,

        Boolean active,

        @DecimalMin(value = "0", message = "Ngân sách chiến dịch phải lớn hơn hoặc bằng 0.")
        BigDecimal maxBudget
) {
    public UpsertVoucherRequest(
            String code,
            String title,
            String description,
            DiscountType discountType,
            BigDecimal discountValue,
            BigDecimal maxDiscount,
            BigDecimal minOrderAmount,
            Integer usageLimit,
            Integer perUserLimit,
            Boolean firstOrderOnly,
            Instant startsAt,
            Instant expiresAt,
            Boolean active
    ) {
        this(code, title, description, discountType, discountValue, maxDiscount, minOrderAmount,
                usageLimit, perUserLimit, firstOrderOnly, startsAt, expiresAt, active, null);
    }
}
