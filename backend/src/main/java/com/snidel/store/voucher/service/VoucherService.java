package com.snidel.store.voucher.service;

import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.ConflictException;
import com.snidel.store.shared.exception.NotFoundException;
import com.snidel.store.voucher.api.AppliedVoucher;
import com.snidel.store.voucher.api.VoucherApi;
import com.snidel.store.voucher.api.VoucherSummary;
import com.snidel.store.voucher.domain.DiscountType;
import com.snidel.store.voucher.dto.request.UpsertVoucherRequest;
import com.snidel.store.voucher.dto.request.VoucherPreviewRequest;
import com.snidel.store.voucher.dto.response.ActiveVoucherResponse;
import com.snidel.store.voucher.dto.response.VoucherPreviewResponse;
import com.snidel.store.voucher.dto.response.VoucherResponse;
import com.snidel.store.voucher.entity.Voucher;
import com.snidel.store.voucher.repository.VoucherRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

import static com.snidel.store.shared.util.Texts.normalizeBlankToNull;

@Service
@RequiredArgsConstructor
public class VoucherService implements VoucherApi {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final VoucherRepository voucherRepository;
    private final Clock clock;

    // ---------------------------------------------------------------------
    // Public storefront operations
    // ---------------------------------------------------------------------

    public List<ActiveVoucherResponse> listActive(BigDecimal subtotal) {
        BigDecimal safeSubtotal = nonNegative(subtotal);
        Instant now = Instant.now(clock);
        return voucherRepository.findByActiveTrueOrderByCreatedAtDescIdDesc().stream()
                .filter(v -> isAvailableAt(v, now))
                .map(v -> {
                    boolean eligible = safeSubtotal.compareTo(nonNegative(v.getMinOrderAmount())) >= 0;
                    BigDecimal shortfall = eligible
                            ? BigDecimal.ZERO
                            : nonNegative(v.getMinOrderAmount()).subtract(safeSubtotal);
                    BigDecimal estimatedDiscount = computeDiscounts(v, safeSubtotal, BigDecimal.ZERO)
                            .discountAmount();
                    return new ActiveVoucherResponse(
                            v.getId(),
                            v.getCode(),
                            v.getTitle(),
                            v.getDescription(),
                            v.getDiscountType(),
                            v.getDiscountValue(),
                            v.getMaxDiscount(),
                            nonNegative(v.getMinOrderAmount()),
                            v.getStartsAt(),
                            v.getExpiresAt(),
                            eligible,
                            estimatedDiscount,
                            shortfall
                    );
                })
                .toList();
    }

    public VoucherPreviewResponse preview(VoucherPreviewRequest request) {
        String code = normalizeCode(request.code());
        Voucher voucher = voucherRepository.findByCode(code)
                .orElseThrow(() -> new NotFoundException("VOUCHER_NOT_FOUND", "Mã giảm giá không tồn tại."));

        BigDecimal subtotal = nonNegative(request.subtotal());
        BigDecimal shippingFee = nonNegative(request.shippingFee());
        Instant now = Instant.now(clock);
        Evaluation evaluation = evaluate(voucher, subtotal, shippingFee, now);

        return new VoucherPreviewResponse(
                evaluation.valid(),
                voucher.getCode(),
                voucher.getTitle(),
                voucher.getDiscountType(),
                evaluation.valid() ? evaluation.discountAmount() : BigDecimal.ZERO,
                evaluation.valid() ? evaluation.shippingDiscount() : BigDecimal.ZERO,
                evaluation.reason(),
                nonNegative(voucher.getMinOrderAmount()),
                evaluation.shortfall()
        );
    }

    // ---------------------------------------------------------------------
    // VoucherApi
    // ---------------------------------------------------------------------

    @Override
    public List<VoucherSummary> listActiveVouchers() {
        Instant now = Instant.now(clock);
        return voucherRepository.findByActiveTrueOrderByCreatedAtDescIdDesc().stream()
                .filter(v -> isAvailableAt(v, now))
                .map(v -> new VoucherSummary(
                        v.getCode(),
                        v.getTitle(),
                        v.getDiscountType(),
                        v.getDiscountValue(),
                        v.getMaxDiscount(),
                        nonNegative(v.getMinOrderAmount())
                ))
                .toList();
    }

    @Override
    @Transactional
    public AppliedVoucher applyAndConsumeForOrder(String code, BigDecimal subtotal, BigDecimal shippingFee) {
        String normalizedCode = normalizeCode(code);
        BigDecimal safeSubtotal = nonNegative(subtotal);
        BigDecimal safeShippingFee = nonNegative(shippingFee);
        Instant now = Instant.now(clock);

        Voucher voucher = voucherRepository.findByCode(normalizedCode)
                .orElseThrow(() -> new BadRequestException(
                        "VOUCHER_INVALID", "Mã giảm giá không tồn tại.", "voucherCode"));

        Evaluation evaluation = evaluate(voucher, safeSubtotal, safeShippingFee, now);
        if (!evaluation.valid()) {
            if (isExhausted(voucher)) {
                throw new ConflictException("VOUCHER_USAGE_LIMIT_REACHED", evaluation.reason(), "voucherCode");
            }
            throw new BadRequestException("VOUCHER_INVALID", evaluation.reason(), "voucherCode");
        }

        int updated = voucherRepository.incrementUsedCountIfAvailable(normalizedCode, now);
        if (updated == 0) {
            throw new ConflictException(
                    "VOUCHER_USAGE_LIMIT_REACHED",
                    "Mã giảm giá đã hết lượt sử dụng hoặc không còn hiệu lực.",
                    "voucherCode"
            );
        }

        return new AppliedVoucher(
                voucher.getCode(),
                voucher.getDiscountType(),
                evaluation.discountAmount(),
                evaluation.shippingDiscount()
        );
    }

    // ---------------------------------------------------------------------
    // Admin CRUD
    // ---------------------------------------------------------------------

    public List<VoucherResponse> listAdmin() {
        return voucherRepository.findAllByOrderByCreatedAtDescIdDesc().stream()
                .map(VoucherService::toResponse)
                .toList();
    }

    @Transactional
    public VoucherResponse create(UpsertVoucherRequest request) {
        validateUpsertRequest(request);
        String code = normalizeCode(request.code());
        if (voucherRepository.existsByCode(code)) {
            throw new ConflictException("VOUCHER_CODE_EXISTS", "Mã giảm giá đã tồn tại.", "code");
        }
        Voucher voucher = Voucher.builder()
                .code(code)
                .title(request.title().trim())
                .description(normalizeBlankToNull(request.description()))
                .discountType(request.discountType())
                .discountValue(normalizedDiscountValue(request))
                .maxDiscount(request.discountType() == DiscountType.PERCENT ? request.maxDiscount() : null)
                .minOrderAmount(nonNegative(request.minOrderAmount()))
                .usageLimit(request.usageLimit())
                .usedCount(0)
                .startsAt(request.startsAt())
                .expiresAt(request.expiresAt())
                .active(request.active() != null ? request.active() : true)
                .build();
        return toResponse(voucherRepository.save(voucher));
    }

    @Transactional
    public VoucherResponse update(Long id, UpsertVoucherRequest request) {
        validateUpsertRequest(request);
        Voucher voucher = voucherRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("VOUCHER_NOT_FOUND", "Không tìm thấy mã giảm giá."));

        String code = normalizeCode(request.code());
        if (!code.equals(voucher.getCode()) && voucherRepository.existsByCode(code)) {
            throw new ConflictException("VOUCHER_CODE_EXISTS", "Mã giảm giá đã tồn tại.", "code");
        }

        voucher.setCode(code);
        voucher.setTitle(request.title().trim());
        voucher.setDescription(normalizeBlankToNull(request.description()));
        voucher.setDiscountType(request.discountType());
        voucher.setDiscountValue(normalizedDiscountValue(request));
        voucher.setMaxDiscount(request.discountType() == DiscountType.PERCENT ? request.maxDiscount() : null);
        voucher.setMinOrderAmount(nonNegative(request.minOrderAmount()));
        voucher.setUsageLimit(request.usageLimit());
        voucher.setStartsAt(request.startsAt());
        voucher.setExpiresAt(request.expiresAt());
        if (request.active() != null) {
            voucher.setActive(request.active());
        }
        return toResponse(voucherRepository.save(voucher));
    }

    @Transactional
    public VoucherResponse updateStatus(Long id, boolean active) {
        Voucher voucher = voucherRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("VOUCHER_NOT_FOUND", "Không tìm thấy mã giảm giá."));
        voucher.setActive(active);
        return toResponse(voucherRepository.save(voucher));
    }

    // ---------------------------------------------------------------------
    // Validation & calculation helpers
    // ---------------------------------------------------------------------

    private void validateUpsertRequest(UpsertVoucherRequest request) {
        if (request == null || request.discountType() == null) {
            throw new BadRequestException("INVALID_VOUCHER", "Loại giảm giá không được để trống.", "discountType");
        }
        if (normalizeBlankToNull(request.code()) == null) {
            throw new BadRequestException("INVALID_VOUCHER", "Mã giảm giá không được để trống.", "code");
        }
        if (normalizeBlankToNull(request.title()) == null) {
            throw new BadRequestException("INVALID_VOUCHER", "Tiêu đề không được để trống.", "title");
        }
        BigDecimal discountValue = request.discountValue() != null ? request.discountValue() : BigDecimal.ZERO;
        if (discountValue.compareTo(BigDecimal.ZERO) < 0) {
            throw new BadRequestException("INVALID_VOUCHER", "Giá trị giảm giá phải lớn hơn hoặc bằng 0.", "discountValue");
        }
        switch (request.discountType()) {
            case PERCENT -> {
                if (discountValue.compareTo(BigDecimal.ONE) < 0 || discountValue.compareTo(HUNDRED) > 0) {
                    throw new BadRequestException(
                            "INVALID_VOUCHER", "Giá trị giảm phần trăm phải từ 1 đến 100.", "discountValue");
                }
                if (request.maxDiscount() != null && request.maxDiscount().compareTo(BigDecimal.ZERO) <= 0) {
                    throw new BadRequestException(
                            "INVALID_VOUCHER", "Giảm tối đa phải lớn hơn 0.", "maxDiscount");
                }
            }
            case FIXED -> {
                if (discountValue.compareTo(BigDecimal.ZERO) <= 0) {
                    throw new BadRequestException(
                            "INVALID_VOUCHER", "Giá trị giảm cố định phải lớn hơn 0.", "discountValue");
                }
                if (request.maxDiscount() != null) {
                    throw new BadRequestException(
                            "INVALID_VOUCHER", "Giảm tối đa chỉ áp dụng cho mã giảm theo phần trăm.", "maxDiscount");
                }
            }
            case FREESHIP -> {
                if (discountValue.compareTo(BigDecimal.ZERO) != 0) {
                    throw new BadRequestException(
                            "INVALID_VOUCHER", "Mã miễn phí vận chuyển phải có giá trị giảm bằng 0.", "discountValue");
                }
                if (request.maxDiscount() != null) {
                    throw new BadRequestException(
                            "INVALID_VOUCHER", "Giảm tối đa chỉ áp dụng cho mã giảm theo phần trăm.", "maxDiscount");
                }
            }
        }
        if (request.minOrderAmount() != null && request.minOrderAmount().compareTo(BigDecimal.ZERO) < 0) {
            throw new BadRequestException(
                    "INVALID_VOUCHER", "Giá trị đơn tối thiểu phải lớn hơn hoặc bằng 0.", "minOrderAmount");
        }
        if (request.usageLimit() != null && request.usageLimit() < 1) {
            throw new BadRequestException("INVALID_VOUCHER", "Giới hạn lượt dùng phải lớn hơn hoặc bằng 1.", "usageLimit");
        }
        if (request.startsAt() != null && request.expiresAt() != null
                && !request.expiresAt().isAfter(request.startsAt())) {
            throw new BadRequestException(
                    "INVALID_VOUCHER", "Thời gian kết thúc phải sau thời gian bắt đầu.", "expiresAt");
        }
    }

    private static BigDecimal normalizedDiscountValue(UpsertVoucherRequest request) {
        if (request.discountValue() == null || request.discountType() == DiscountType.FREESHIP) {
            return BigDecimal.ZERO;
        }
        return request.discountValue();
    }

    private Evaluation evaluate(Voucher voucher, BigDecimal subtotal, BigDecimal shippingFee, Instant now) {
        BigDecimal minOrder = nonNegative(voucher.getMinOrderAmount());
        BigDecimal shortfall = subtotal.compareTo(minOrder) < 0 ? minOrder.subtract(subtotal) : BigDecimal.ZERO;

        if (!voucher.isActive()) {
            return Evaluation.invalid("Mã giảm giá đã bị tạm dừng.", shortfall);
        }
        if (voucher.getStartsAt() != null && now.isBefore(voucher.getStartsAt())) {
            return Evaluation.invalid("Mã giảm giá chưa đến thời gian áp dụng.", shortfall);
        }
        if (voucher.getExpiresAt() != null && !now.isBefore(voucher.getExpiresAt())) {
            return Evaluation.invalid("Mã giảm giá đã hết hạn.", shortfall);
        }
        if (isExhausted(voucher)) {
            return Evaluation.invalid("Mã giảm giá đã hết lượt sử dụng.", shortfall);
        }
        if (shortfall.compareTo(BigDecimal.ZERO) > 0) {
            return Evaluation.invalid(
                    "Đơn hàng chưa đủ giá trị tối thiểu, cần thêm " + formatVnd(shortfall) + "₫ để sử dụng mã này.",
                    shortfall
            );
        }
        Discounts discounts = computeDiscounts(voucher, subtotal, shippingFee);
        return new Evaluation(true, null, discounts.discountAmount(), discounts.shippingDiscount(), BigDecimal.ZERO);
    }

    private Discounts computeDiscounts(Voucher voucher, BigDecimal subtotal, BigDecimal shippingFee) {
        return switch (voucher.getDiscountType()) {
            case PERCENT -> {
                BigDecimal value = nonNegative(voucher.getDiscountValue());
                BigDecimal raw = subtotal.multiply(value).divide(HUNDRED, 0, RoundingMode.HALF_UP);
                BigDecimal capped = voucher.getMaxDiscount() != null
                        ? raw.min(nonNegative(voucher.getMaxDiscount()))
                        : raw;
                yield new Discounts(capped.min(subtotal), BigDecimal.ZERO);
            }
            case FIXED -> new Discounts(nonNegative(voucher.getDiscountValue()).min(subtotal), BigDecimal.ZERO);
            case FREESHIP -> new Discounts(BigDecimal.ZERO, nonNegative(shippingFee));
        };
    }

    private static boolean isExhausted(Voucher voucher) {
        return voucher.getUsageLimit() != null
                && voucher.getUsedCount() != null
                && voucher.getUsedCount() >= voucher.getUsageLimit();
    }

    private static boolean isAvailableAt(Voucher voucher, Instant now) {
        if (!voucher.isActive()) {
            return false;
        }
        if (voucher.getStartsAt() != null && now.isBefore(voucher.getStartsAt())) {
            return false;
        }
        if (voucher.getExpiresAt() != null && !now.isBefore(voucher.getExpiresAt())) {
            return false;
        }
        return !isExhausted(voucher);
    }

    private static String normalizeCode(String code) {
        return code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
    }

    private static BigDecimal nonNegative(BigDecimal value) {
        if (value == null || value.compareTo(BigDecimal.ZERO) < 0) {
            return BigDecimal.ZERO;
        }
        return value;
    }

    private static String formatVnd(BigDecimal amount) {
        return NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN")).format(amount);
    }

    private static VoucherResponse toResponse(Voucher v) {
        Integer remainingUses = v.getUsageLimit() == null
                ? null
                : Math.max(0, v.getUsageLimit() - (v.getUsedCount() != null ? v.getUsedCount() : 0));
        return new VoucherResponse(
                v.getId(),
                v.getCode(),
                v.getTitle(),
                v.getDescription(),
                v.getDiscountType(),
                v.getDiscountValue(),
                v.getMaxDiscount(),
                nonNegative(v.getMinOrderAmount()),
                v.getUsageLimit(),
                v.getUsedCount(),
                remainingUses,
                v.getStartsAt(),
                v.getExpiresAt(),
                v.isActive(),
                v.getCreatedAt(),
                v.getUpdatedAt()
        );
    }

    private record Discounts(BigDecimal discountAmount, BigDecimal shippingDiscount) {
    }

    private record Evaluation(
            boolean valid,
            String reason,
            BigDecimal discountAmount,
            BigDecimal shippingDiscount,
            BigDecimal shortfall
    ) {
        static Evaluation invalid(String reason, BigDecimal shortfall) {
            return new Evaluation(false, reason, BigDecimal.ZERO, BigDecimal.ZERO, shortfall);
        }
    }
}
