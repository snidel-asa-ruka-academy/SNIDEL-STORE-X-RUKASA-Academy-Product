package com.snidel.store.voucher.service;

import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.ConflictException;
import com.snidel.store.shared.exception.NotFoundException;
import com.snidel.store.voucher.api.AppliedVoucher;
import com.snidel.store.voucher.api.VoucherSummary;
import com.snidel.store.voucher.domain.DiscountType;
import com.snidel.store.voucher.dto.request.UpsertVoucherRequest;
import com.snidel.store.voucher.dto.request.VoucherPreviewRequest;
import com.snidel.store.voucher.dto.response.ActiveVoucherResponse;
import com.snidel.store.voucher.dto.response.VoucherPreviewResponse;
import com.snidel.store.voucher.dto.response.VoucherResponse;
import com.snidel.store.voucher.entity.Voucher;
import com.snidel.store.voucher.entity.VoucherUsage;
import com.snidel.store.voucher.repository.VoucherRepository;
import com.snidel.store.voucher.repository.VoucherUsageRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VoucherServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-24T10:00:00Z");

    @Mock
    private VoucherRepository voucherRepository;

    @Mock
    private VoucherUsageRepository voucherUsageRepository;

    @Mock
    private OrderRepository orderRepository;

    private VoucherService service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        service = new VoucherService(voucherRepository, voucherUsageRepository, orderRepository, clock);
    }

    private static Voucher percentVoucher() {
        Voucher v = Voucher.builder()
                .code("WELCOME10")
                .title("Giảm 10% tối đa 300.000₫")
                .discountType(DiscountType.PERCENT)
                .discountValue(new BigDecimal("10"))
                .maxDiscount(new BigDecimal("300000"))
                .minOrderAmount(BigDecimal.ZERO)
                .active(true)
                .build();
        v.setId(1L);
        return v;
    }

    private static Voucher fixedVoucher() {
        Voucher v = Voucher.builder()
                .code("SNIDEL200")
                .title("Giảm 200.000₫")
                .discountType(DiscountType.FIXED)
                .discountValue(new BigDecimal("200000"))
                .minOrderAmount(new BigDecimal("2000000"))
                .active(true)
                .build();
        v.setId(2L);
        return v;
    }

    private static Voucher freeshipVoucher() {
        Voucher v = Voucher.builder()
                .code("FREESHIP")
                .title("Miễn phí vận chuyển")
                .discountType(DiscountType.FREESHIP)
                .discountValue(BigDecimal.ZERO)
                .minOrderAmount(new BigDecimal("1000000"))
                .active(true)
                .build();
        v.setId(3L);
        return v;
    }

    // ------------------------------------------------------------------
    // listActive
    // ------------------------------------------------------------------

    @Test
    void listActive_percentWithCap_estimatesDiscountAndEligibility() {
        when(voucherRepository.findByActiveTrueOrderByCreatedAtDescIdDesc())
                .thenReturn(List.of(percentVoucher()));

        List<ActiveVoucherResponse> result = service.listActive(new BigDecimal("5000000"));

        assertThat(result).hasSize(1);
        ActiveVoucherResponse r = result.get(0);
        assertThat(r.code()).isEqualTo("WELCOME10");
        assertThat(r.eligible()).isTrue();
        assertThat(r.estimatedDiscount()).isEqualByComparingTo("300000");
        assertThat(r.shortfall()).isEqualByComparingTo("0");
    }

    @Test
    void listActive_fixedBelowMinOrder_reportsShortfallSuggestion() {
        when(voucherRepository.findByActiveTrueOrderByCreatedAtDescIdDesc())
                .thenReturn(List.of(fixedVoucher()));

        List<ActiveVoucherResponse> result = service.listActive(new BigDecimal("1500000"));

        ActiveVoucherResponse r = result.get(0);
        assertThat(r.eligible()).isFalse();
        assertThat(r.shortfall()).isEqualByComparingTo("500000");
        assertThat(r.estimatedDiscount()).isEqualByComparingTo("200000");
    }

    @Test
    void listActive_freeship_eligibleWhenSubtotalMeetsMin() {
        when(voucherRepository.findByActiveTrueOrderByCreatedAtDescIdDesc())
                .thenReturn(List.of(freeshipVoucher()));

        List<ActiveVoucherResponse> result = service.listActive(new BigDecimal("1200000"));

        ActiveVoucherResponse r = result.get(0);
        assertThat(r.eligible()).isTrue();
        assertThat(r.shortfall()).isEqualByComparingTo("0");
        assertThat(r.estimatedDiscount()).isEqualByComparingTo("0");
    }

    @Test
    void listActive_excludesInactiveExpiredAndExhausted() {
        Voucher inactive = percentVoucher();
        inactive.setCode("INACTIVE");
        inactive.setActive(false);

        Voucher expired = percentVoucher();
        expired.setCode("EXPIRED");
        expired.setExpiresAt(NOW.minusSeconds(60));

        Voucher notStarted = percentVoucher();
        notStarted.setCode("FUTURE");
        notStarted.setStartsAt(NOW.plusSeconds(3600));

        Voucher exhausted = percentVoucher();
        exhausted.setCode("EXHAUSTED");
        exhausted.setUsageLimit(5);
        exhausted.setUsedCount(5);

        Voucher active = percentVoucher();
        active.setCode("ACTIVE");

        when(voucherRepository.findByActiveTrueOrderByCreatedAtDescIdDesc())
                .thenReturn(List.of(inactive, expired, notStarted, exhausted, active));

        List<ActiveVoucherResponse> result = service.listActive(new BigDecimal("1000000"));

        assertThat(result).extracting(ActiveVoucherResponse::code).containsExactly("ACTIVE");
    }

    @Test
    void listActive_nullSubtotal_treatedAsZero() {
        when(voucherRepository.findByActiveTrueOrderByCreatedAtDescIdDesc())
                .thenReturn(List.of(percentVoucher()));

        List<ActiveVoucherResponse> result = service.listActive(null);

        assertThat(result.get(0).eligible()).isTrue();
        assertThat(result.get(0).estimatedDiscount()).isEqualByComparingTo("0");
    }

    // ------------------------------------------------------------------
    // preview
    // ------------------------------------------------------------------

    @Test
    void preview_percent_capsAtMaxDiscount() {
        when(voucherRepository.findByCode("WELCOME10")).thenReturn(Optional.of(percentVoucher()));

        VoucherPreviewResponse res = service.preview(
                new VoucherPreviewRequest("welcome10", new BigDecimal("5000000"), BigDecimal.ZERO));

        assertThat(res.valid()).isTrue();
        assertThat(res.code()).isEqualTo("WELCOME10");
        assertThat(res.discountType()).isEqualTo(DiscountType.PERCENT);
        assertThat(res.discountAmount()).isEqualByComparingTo("300000");
        assertThat(res.shippingDiscount()).isEqualByComparingTo("0");
        assertThat(res.reason()).isNull();
        assertThat(res.shortfall()).isEqualByComparingTo("0");
    }

    @Test
    void preview_percent_belowCapUsesExactPercentage() {
        when(voucherRepository.findByCode("WELCOME10")).thenReturn(Optional.of(percentVoucher()));

        VoucherPreviewResponse res = service.preview(
                new VoucherPreviewRequest("WELCOME10", new BigDecimal("1000000"), BigDecimal.ZERO));

        assertThat(res.valid()).isTrue();
        assertThat(res.discountAmount()).isEqualByComparingTo("100000");
    }

    @Test
    void preview_fixed_returnsDiscountAmount() {
        when(voucherRepository.findByCode("SNIDEL200")).thenReturn(Optional.of(fixedVoucher()));

        VoucherPreviewResponse res = service.preview(
                new VoucherPreviewRequest("SNIDEL200", new BigDecimal("2500000"), new BigDecimal("30000")));

        assertThat(res.valid()).isTrue();
        assertThat(res.discountAmount()).isEqualByComparingTo("200000");
        assertThat(res.shippingDiscount()).isEqualByComparingTo("0");
    }

    @Test
    void preview_freeship_returnsShippingDiscount() {
        when(voucherRepository.findByCode("FREESHIP")).thenReturn(Optional.of(freeshipVoucher()));

        VoucherPreviewResponse res = service.preview(
                new VoucherPreviewRequest("FREESHIP", new BigDecimal("1200000"), new BigDecimal("30000")));

        assertThat(res.valid()).isTrue();
        assertThat(res.discountAmount()).isEqualByComparingTo("0");
        assertThat(res.shippingDiscount()).isEqualByComparingTo("30000");
    }

    @Test
    void preview_minOrderNotMet_returnsInvalidWithShortfallSuggestion() {
        when(voucherRepository.findByCode("SNIDEL200")).thenReturn(Optional.of(fixedVoucher()));

        VoucherPreviewResponse res = service.preview(
                new VoucherPreviewRequest("SNIDEL200", new BigDecimal("1500000"), BigDecimal.ZERO));

        assertThat(res.valid()).isFalse();
        assertThat(res.discountAmount()).isEqualByComparingTo("0");
        assertThat(res.shortfall()).isEqualByComparingTo("500000");
        assertThat(res.minOrderAmount()).isEqualByComparingTo("2000000");
        assertThat(res.reason()).contains("500.000");
    }

    @Test
    void preview_inactive_returnsInvalid() {
        Voucher v = percentVoucher();
        v.setActive(false);
        when(voucherRepository.findByCode("WELCOME10")).thenReturn(Optional.of(v));

        VoucherPreviewResponse res = service.preview(
                new VoucherPreviewRequest("WELCOME10", new BigDecimal("1000000"), BigDecimal.ZERO));

        assertThat(res.valid()).isFalse();
        assertThat(res.reason()).contains("tạm dừng");
    }

    @Test
    void preview_expired_returnsInvalid() {
        Voucher v = percentVoucher();
        v.setExpiresAt(NOW.minusSeconds(1));
        when(voucherRepository.findByCode("WELCOME10")).thenReturn(Optional.of(v));

        VoucherPreviewResponse res = service.preview(
                new VoucherPreviewRequest("WELCOME10", new BigDecimal("1000000"), BigDecimal.ZERO));

        assertThat(res.valid()).isFalse();
        assertThat(res.reason()).contains("hết hạn");
    }

    @Test
    void preview_notStarted_returnsInvalid() {
        Voucher v = percentVoucher();
        v.setStartsAt(NOW.plusSeconds(3600));
        when(voucherRepository.findByCode("WELCOME10")).thenReturn(Optional.of(v));

        VoucherPreviewResponse res = service.preview(
                new VoucherPreviewRequest("WELCOME10", new BigDecimal("1000000"), BigDecimal.ZERO));

        assertThat(res.valid()).isFalse();
        assertThat(res.reason()).contains("chưa đến");
    }

    @Test
    void preview_usageLimitReached_returnsInvalid() {
        Voucher v = percentVoucher();
        v.setUsageLimit(10);
        v.setUsedCount(10);
        when(voucherRepository.findByCode("WELCOME10")).thenReturn(Optional.of(v));

        VoucherPreviewResponse res = service.preview(
                new VoucherPreviewRequest("WELCOME10", new BigDecimal("1000000"), BigDecimal.ZERO));

        assertThat(res.valid()).isFalse();
        assertThat(res.reason()).contains("hết lượt");
    }

    @Test
    void preview_unknownCode_throws404() {
        when(voucherRepository.findByCode("NOPE")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.preview(
                new VoucherPreviewRequest("NOPE", new BigDecimal("1000000"), null)))
                .isInstanceOf(NotFoundException.class);
    }

    // ------------------------------------------------------------------
    // applyAndConsumeForOrder
    // ------------------------------------------------------------------

    @Test
    void applyAndConsume_percent_success_incrementsAtomically() {
        when(voucherRepository.findByCode("WELCOME10")).thenReturn(Optional.of(percentVoucher()));
        when(voucherRepository.consumeWithBudgetIfAvailable(eq("WELCOME10"), any(BigDecimal.class), eq(NOW))).thenReturn(1);

        AppliedVoucher applied = service.applyAndConsumeForOrder(
                " welcome10 ", new BigDecimal("5000000"), BigDecimal.ZERO);

        assertThat(applied.code()).isEqualTo("WELCOME10");
        assertThat(applied.discountType()).isEqualTo(DiscountType.PERCENT);
        assertThat(applied.discountAmount()).isEqualByComparingTo("300000");
        assertThat(applied.shippingDiscount()).isEqualByComparingTo("0");
        verify(voucherRepository).consumeWithBudgetIfAvailable(eq("WELCOME10"), any(BigDecimal.class), eq(NOW));
    }

    @Test
    void applyAndConsume_fixed_success() {
        when(voucherRepository.findByCode("SNIDEL200")).thenReturn(Optional.of(fixedVoucher()));
        when(voucherRepository.consumeWithBudgetIfAvailable(eq("SNIDEL200"), any(BigDecimal.class), eq(NOW))).thenReturn(1);

        AppliedVoucher applied = service.applyAndConsumeForOrder(
                "SNIDEL200", new BigDecimal("2500000"), BigDecimal.ZERO);

        assertThat(applied.discountAmount()).isEqualByComparingTo("200000");
        assertThat(applied.shippingDiscount()).isEqualByComparingTo("0");
    }

    @Test
    void applyAndConsume_freeship_success() {
        when(voucherRepository.findByCode("FREESHIP")).thenReturn(Optional.of(freeshipVoucher()));
        when(voucherRepository.consumeWithBudgetIfAvailable(eq("FREESHIP"), any(BigDecimal.class), eq(NOW))).thenReturn(1);

        AppliedVoucher applied = service.applyAndConsumeForOrder(
                "FREESHIP", new BigDecimal("1500000"), new BigDecimal("30000"));

        assertThat(applied.discountType()).isEqualTo(DiscountType.FREESHIP);
        assertThat(applied.discountAmount()).isEqualByComparingTo("0");
        assertThat(applied.shippingDiscount()).isEqualByComparingTo("30000");
    }

    @Test
    void applyAndConsume_minOrderNotMet_throwsBadRequestWithoutIncrement() {
        when(voucherRepository.findByCode("SNIDEL200")).thenReturn(Optional.of(fixedVoucher()));

        assertThatThrownBy(() -> service.applyAndConsumeForOrder(
                "SNIDEL200", new BigDecimal("1500000"), BigDecimal.ZERO))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("500.000");

        verify(voucherRepository, never()).consumeWithBudgetIfAvailable(anyString(), any(), any());
    }

    @Test
    void applyAndConsume_inactive_throwsBadRequest() {
        Voucher v = percentVoucher();
        v.setActive(false);
        when(voucherRepository.findByCode("WELCOME10")).thenReturn(Optional.of(v));

        assertThatThrownBy(() -> service.applyAndConsumeForOrder(
                "WELCOME10", new BigDecimal("1000000"), BigDecimal.ZERO))
                .isInstanceOf(BadRequestException.class);

        verify(voucherRepository, never()).consumeWithBudgetIfAvailable(anyString(), any(), any());
    }

    @Test
    void applyAndConsume_expired_throwsBadRequest() {
        Voucher v = percentVoucher();
        v.setExpiresAt(NOW.minusSeconds(1));
        when(voucherRepository.findByCode("WELCOME10")).thenReturn(Optional.of(v));

        assertThatThrownBy(() -> service.applyAndConsumeForOrder(
                "WELCOME10", new BigDecimal("1000000"), BigDecimal.ZERO))
                .isInstanceOf(BadRequestException.class);

        verify(voucherRepository, never()).consumeWithBudgetIfAvailable(anyString(), any(), any());
    }

    @Test
    void applyAndConsume_usageLimitExceeded_throwsConflict() {
        Voucher v = percentVoucher();
        v.setUsageLimit(3);
        v.setUsedCount(3);
        when(voucherRepository.findByCode("WELCOME10")).thenReturn(Optional.of(v));

        assertThatThrownBy(() -> service.applyAndConsumeForOrder(
                "WELCOME10", new BigDecimal("1000000"), BigDecimal.ZERO))
                .isInstanceOf(ConflictException.class);

        verify(voucherRepository, never()).consumeWithBudgetIfAvailable(anyString(), any(), any());
    }

    @Test
    void applyAndConsume_atomicIncrementFailure_throwsConflict() {
        when(voucherRepository.findByCode("WELCOME10")).thenReturn(Optional.of(percentVoucher()));
        when(voucherRepository.consumeWithBudgetIfAvailable(eq("WELCOME10"), any(BigDecimal.class), eq(NOW))).thenReturn(0);

        assertThatThrownBy(() -> service.applyAndConsumeForOrder(
                "WELCOME10", new BigDecimal("1000000"), BigDecimal.ZERO))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("hết lượt");
    }

    @Test
    void applyAndConsume_unknownCode_throwsBadRequest() {
        when(voucherRepository.findByCode("NOPE")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.applyAndConsumeForOrder(
                "NOPE", new BigDecimal("1000000"), BigDecimal.ZERO))
                .isInstanceOf(BadRequestException.class);
    }

    // ------------------------------------------------------------------
    // VoucherApi listActiveVouchers (AI Stylist context)
    // ------------------------------------------------------------------

    @Test
    void listActiveVouchers_returnsSummariesForActiveVouchersOnly() {
        Voucher inactive = percentVoucher();
        inactive.setActive(false);
        when(voucherRepository.findByActiveTrueOrderByCreatedAtDescIdDesc())
                .thenReturn(List.of(fixedVoucher(), inactive, freeshipVoucher()));

        List<VoucherSummary> summaries = service.listActiveVouchers();

        assertThat(summaries).extracting(VoucherSummary::code)
                .containsExactly("SNIDEL200", "FREESHIP");
        assertThat(summaries.get(0).minOrderAmount()).isEqualByComparingTo("2000000");
    }

    // ------------------------------------------------------------------
    // Admin CRUD
    // ------------------------------------------------------------------

    private static UpsertVoucherRequest validPercentRequest(String code) {
        return new UpsertVoucherRequest(
                code, "Giảm 15%", "Mô tả", DiscountType.PERCENT,
                new BigDecimal("15"), new BigDecimal("400000"), new BigDecimal("500000"),
                100, null, null, null, null, true);
    }

    @Test
    void create_normalizesCodeAndPersists() {
        when(voucherRepository.existsByCode("SUMMER15")).thenReturn(false);
        when(voucherRepository.save(any(Voucher.class))).thenAnswer(inv -> inv.getArgument(0));

        VoucherResponse res = service.create(validPercentRequest(" summer15 "));

        ArgumentCaptor<Voucher> captor = ArgumentCaptor.forClass(Voucher.class);
        verify(voucherRepository).save(captor.capture());
        Voucher saved = captor.getValue();
        assertThat(saved.getCode()).isEqualTo("SUMMER15");
        assertThat(saved.getUsedCount()).isZero();
        assertThat(saved.isActive()).isTrue();
        assertThat(saved.getDiscountType()).isEqualTo(DiscountType.PERCENT);
        assertThat(res.code()).isEqualTo("SUMMER15");
        assertThat(res.remainingUses()).isEqualTo(100);
    }

    @Test
    void create_duplicateCode_throwsConflict() {
        when(voucherRepository.existsByCode("WELCOME10")).thenReturn(true);

        assertThatThrownBy(() -> service.create(validPercentRequest("welcome10")))
                .isInstanceOf(ConflictException.class);

        verify(voucherRepository, never()).save(any());
    }

    @Test
    void create_percentAbove100_throwsBadRequest() {
        UpsertVoucherRequest invalid = new UpsertVoucherRequest(
                "BAD", "Bad", null, DiscountType.PERCENT,
                new BigDecimal("150"), null, BigDecimal.ZERO, null, null, null, null, null, true);

        assertThatThrownBy(() -> service.create(invalid))
                .isInstanceOf(BadRequestException.class);

        verify(voucherRepository, never()).save(any());
    }

    @Test
    void create_fixedWithMaxDiscount_throwsBadRequest() {
        UpsertVoucherRequest invalid = new UpsertVoucherRequest(
                "BAD", "Bad", null, DiscountType.FIXED,
                new BigDecimal("100000"), new BigDecimal("50000"), BigDecimal.ZERO, null, null, null, null, null, true);

        assertThatThrownBy(() -> service.create(invalid))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void create_freeshipWithNonZeroValue_throwsBadRequest() {
        UpsertVoucherRequest invalid = new UpsertVoucherRequest(
                "BAD", "Bad", null, DiscountType.FREESHIP,
                new BigDecimal("10000"), null, BigDecimal.ZERO, null, null, null, null, null, true);

        assertThatThrownBy(() -> service.create(invalid))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void create_expiresBeforeStarts_throwsBadRequest() {
        UpsertVoucherRequest invalid = new UpsertVoucherRequest(
                "BAD", "Bad", null, DiscountType.FIXED,
                new BigDecimal("100000"), null, BigDecimal.ZERO, null, null, null,
                NOW.plusSeconds(60), NOW, true);

        assertThatThrownBy(() -> service.create(invalid))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void update_changesFieldsAndKeepsUsedCount() {
        Voucher existing = percentVoucher();
        existing.setUsedCount(7);
        when(voucherRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(voucherRepository.existsByCode(eq("SUMMER15"))).thenReturn(false);
        when(voucherRepository.save(any(Voucher.class))).thenAnswer(inv -> inv.getArgument(0));

        VoucherResponse res = service.update(1L, validPercentRequest("SUMMER15"));

        assertThat(res.code()).isEqualTo("SUMMER15");
        assertThat(res.title()).isEqualTo("Giảm 15%");
        assertThat(res.usedCount()).isEqualTo(7);
        assertThat(res.remainingUses()).isEqualTo(93);
    }

    @Test
    void update_unknownId_throwsNotFound() {
        when(voucherRepository.findById(404L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.update(404L, validPercentRequest("SUMMER15")))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void updateStatus_togglesActive() {
        Voucher existing = percentVoucher();
        when(voucherRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(voucherRepository.save(any(Voucher.class))).thenAnswer(inv -> inv.getArgument(0));

        VoucherResponse res = service.updateStatus(1L, false);

        assertThat(res.active()).isFalse();
        assertThat(existing.isActive()).isFalse();
    }

    @Test
    void updateStatus_unknownId_throwsNotFound() {
        when(voucherRepository.findById(404L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.updateStatus(404L, true))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void listAdmin_mapsRemainingUses() {
        Voucher v = percentVoucher();
        v.setUsageLimit(10);
        v.setUsedCount(4);
        when(voucherRepository.findAllByOrderByCreatedAtDescIdDesc()).thenReturn(List.of(v));

        List<VoucherResponse> result = service.listAdmin();

        assertThat(result).hasSize(1);
        assertThat(result.get(0).remainingUses()).isEqualTo(6);
    }

    @Test
    void create_mapsPerUserLimitAndFirstOrderOnly() {
        when(voucherRepository.existsByCode("SUMMER15")).thenReturn(false);
        when(voucherRepository.save(any(Voucher.class))).thenAnswer(inv -> inv.getArgument(0));
        UpsertVoucherRequest request = new UpsertVoucherRequest(
                "summer15", "Giảm 15%", "Mô tả", DiscountType.PERCENT,
                new BigDecimal("15"), new BigDecimal("400000"), new BigDecimal("500000"),
                100, 1, true, null, null, true);

        VoucherResponse res = service.create(request);

        assertThat(res.perUserLimit()).isEqualTo(1);
        assertThat(res.firstOrderOnly()).isTrue();
        verify(voucherRepository).save(any(Voucher.class));
    }

    // ------------------------------------------------------------------
    // Anti-abuse: per-user limit & first-order-only
    // ------------------------------------------------------------------

    @Test
    void applyAndConsume_perUserLimitReached_throws409() {
        Voucher v = percentVoucher();
        v.setPerUserLimit(1);
        v.setFirstOrderOnly(true);
        when(voucherRepository.findByCode("WELCOME10")).thenReturn(Optional.of(v));
        when(voucherUsageRepository.countByVoucherIdAndUserId(1L, 7L)).thenReturn(1L);

        assertThatThrownBy(() -> service.applyAndConsumeForOrder(
                "WELCOME10", new BigDecimal("1000000"), BigDecimal.ZERO, 7L, null))
                .isInstanceOfSatisfying(ConflictException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo("VOUCHER_USER_LIMIT_REACHED"));

        verify(voucherRepository, never()).consumeWithBudgetIfAvailable(anyString(), any(), any());
    }

    @Test
    void applyAndConsume_perUserLimitReachedForGuest_throws409() {
        Voucher v = percentVoucher();
        v.setPerUserLimit(2);
        when(voucherRepository.findByCode("WELCOME10")).thenReturn(Optional.of(v));
        when(voucherUsageRepository.countByVoucherIdAndGuestEmail(1L, "guest@snidel.vn")).thenReturn(2L);

        assertThatThrownBy(() -> service.applyAndConsumeForOrder(
                "WELCOME10", new BigDecimal("1000000"), BigDecimal.ZERO, null, " Guest@Snidel.VN "))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("hết số lượt");

        verify(voucherRepository, never()).consumeWithBudgetIfAvailable(anyString(), any(), any());
    }

    @Test
    void applyAndConsume_perUserLimitUnderCount_passes() {
        Voucher v = percentVoucher();
        v.setPerUserLimit(3);
        when(voucherRepository.findByCode("WELCOME10")).thenReturn(Optional.of(v));
        when(voucherUsageRepository.countByVoucherIdAndUserId(1L, 7L)).thenReturn(2L);
        when(voucherRepository.consumeWithBudgetIfAvailable(eq("WELCOME10"), any(BigDecimal.class), eq(NOW))).thenReturn(1);

        AppliedVoucher applied = service.applyAndConsumeForOrder(
                "WELCOME10", new BigDecimal("1000000"), BigDecimal.ZERO, 7L, null);

        assertThat(applied.code()).isEqualTo("WELCOME10");
    }

    @Test
    void applyAndConsume_firstOrderOnly_userHasPriorOrder_throws400() {
        Voucher v = percentVoucher();
        v.setFirstOrderOnly(true);
        when(voucherRepository.findByCode("WELCOME10")).thenReturn(Optional.of(v));
        when(orderRepository.existsByUserIdAndStatusNotIn(eq(7L), any())).thenReturn(true);

        assertThatThrownBy(() -> service.applyAndConsumeForOrder(
                "WELCOME10", new BigDecimal("1000000"), BigDecimal.ZERO, 7L, null))
                .isInstanceOfSatisfying(BadRequestException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo("VOUCHER_FIRST_ORDER_ONLY"));

        verify(voucherRepository, never()).consumeWithBudgetIfAvailable(anyString(), any(), any());
    }

    @Test
    void applyAndConsume_firstOrderOnly_guestHasPriorOrder_throws400() {
        Voucher v = percentVoucher();
        v.setFirstOrderOnly(true);
        when(voucherRepository.findByCode("WELCOME10")).thenReturn(Optional.of(v));
        when(orderRepository.existsByGuestEmailAndStatusNotIn(eq("guest@snidel.vn"), any())).thenReturn(true);

        assertThatThrownBy(() -> service.applyAndConsumeForOrder(
                "WELCOME10", new BigDecimal("1000000"), BigDecimal.ZERO, null, "Guest@Snidel.VN "))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("đơn hàng đầu tiên");
    }

    @Test
    void applyAndConsume_firstOrderOnly_noPriorOrders_succeeds() {
        Voucher v = percentVoucher();
        v.setFirstOrderOnly(true);
        when(voucherRepository.findByCode("WELCOME10")).thenReturn(Optional.of(v));
        when(orderRepository.existsByUserIdAndStatusNotIn(eq(7L), any())).thenReturn(false);
        when(voucherRepository.consumeWithBudgetIfAvailable(eq("WELCOME10"), any(BigDecimal.class), eq(NOW))).thenReturn(1);

        AppliedVoucher applied = service.applyAndConsumeForOrder(
                "WELCOME10", new BigDecimal("1000000"), BigDecimal.ZERO, 7L, null);

        assertThat(applied.code()).isEqualTo("WELCOME10");
    }

    @Test
    void recordVoucherUsage_savesLedgerRow() {
        Voucher v = percentVoucher();
        when(voucherRepository.findByCode("WELCOME10")).thenReturn(Optional.of(v));
        when(voucherUsageRepository.existsByVoucherIdAndOrderId(1L, 99L)).thenReturn(false);

        service.recordVoucherUsage("welcome10", 99L, 7L, null);

        ArgumentCaptor<VoucherUsage> captor = ArgumentCaptor.forClass(VoucherUsage.class);
        verify(voucherUsageRepository).save(captor.capture());
        assertThat(captor.getValue().getVoucher()).isSameAs(v);
        assertThat(captor.getValue().getOrderId()).isEqualTo(99L);
        assertThat(captor.getValue().getUserId()).isEqualTo(7L);
    }

    @Test
    void recordVoucherUsage_duplicateOrder_isSkipped() {
        Voucher v = percentVoucher();
        when(voucherRepository.findByCode("WELCOME10")).thenReturn(Optional.of(v));
        when(voucherUsageRepository.existsByVoucherIdAndOrderId(1L, 99L)).thenReturn(true);

        service.recordVoucherUsage("WELCOME10", 99L, 7L, null);

        verify(voucherUsageRepository, never()).save(any(VoucherUsage.class));
    }

    @Test
    void recordVoucherUsage_guestEmailNormalized() {
        Voucher v = percentVoucher();
        when(voucherRepository.findByCode("WELCOME10")).thenReturn(Optional.of(v));
        when(voucherUsageRepository.existsByVoucherIdAndOrderId(1L, 99L)).thenReturn(false);

        service.recordVoucherUsage("WELCOME10", 99L, null, "  Guest@Snidel.VN ");

        ArgumentCaptor<VoucherUsage> captor = ArgumentCaptor.forClass(VoucherUsage.class);
        verify(voucherUsageRepository).save(captor.capture());
        assertThat(captor.getValue().getGuestEmail()).isEqualTo("guest@snidel.vn");
        assertThat(captor.getValue().getUserId()).isNull();
    }
}
