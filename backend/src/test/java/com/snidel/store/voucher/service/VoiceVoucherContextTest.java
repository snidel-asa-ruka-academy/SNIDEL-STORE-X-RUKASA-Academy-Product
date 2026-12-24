package com.snidel.store.voucher.service;

import com.snidel.store.catalog.api.CatalogApi;
import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.dto.response.ProductSummaryResponse;
import com.snidel.store.shared.dto.PageMeta;
import com.snidel.store.shared.dto.PageResponse;
import com.snidel.store.voucher.api.VoucherApi;
import com.snidel.store.voucher.api.VoucherSummary;
import com.snidel.store.voucher.domain.DiscountType;
import com.snidel.store.voice.service.VoiceCatalogContextService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class VoiceVoucherContextTest {

    private static ProductSummaryResponse product() {
        return new ProductSummaryResponse(
                11L, "Áo tweed greige", "ao-tweed-greige", "Áo", "1023", null,
                new BigDecimal("1000000"), "https://example.com/img.jpg", true, CatalogStatus.ACTIVE);
    }

    private static List<VoucherSummary> seededSummaries() {
        return List.of(
                new VoucherSummary("WELCOME10", "Giảm 10% tối đa 300.000₫", DiscountType.PERCENT,
                        new BigDecimal("10"), new BigDecimal("300000"), BigDecimal.ZERO),
                new VoucherSummary("SNIDEL200", "Giảm 200.000₫ cho đơn từ 2.000.000₫", DiscountType.FIXED,
                        new BigDecimal("200000"), null, new BigDecimal("2000000")),
                new VoucherSummary("FREESHIP", "Miễn phí vận chuyển", DiscountType.FREESHIP,
                        BigDecimal.ZERO, null, new BigDecimal("1000000"))
        );
    }

    @Test
    void buildCatalogContext_appendsActiveVoucherSummary() {
        CatalogApi catalogApi = mock(CatalogApi.class);
        VoucherApi voucherApi = mock(VoucherApi.class);
        when(catalogApi.listAdminProducts(any())).thenReturn(new PageResponse<>(
                List.of(product()), new PageMeta(0, 20, 1, 1, false)));
        when(catalogApi.findPublicProductBySlug("ao-tweed-greige")).thenReturn(java.util.Optional.empty());
        when(voucherApi.listActiveVouchers()).thenReturn(seededSummaries());

        VoiceCatalogContextService service = new VoiceCatalogContextService(catalogApi, voucherApi);
        String context = service.buildCatalogContext("1023");

        assertThat(context).contains("Mã giảm giá đang hoạt động");
        assertThat(context).contains("WELCOME10");
        assertThat(context).contains("Giảm 10% tối đa 300.000 VND");
        assertThat(context).contains("SNIDEL200");
        assertThat(context).contains("đơn tối thiểu 2.000.000 VND");
        assertThat(context).contains("FREESHIP");
        assertThat(context).contains("Miễn phí vận chuyển");
    }

    @Test
    void buildCatalogContext_voucherFailureDoesNotBreakContext() {
        CatalogApi catalogApi = mock(CatalogApi.class);
        VoucherApi voucherApi = mock(VoucherApi.class);
        when(catalogApi.listAdminProducts(any())).thenReturn(new PageResponse<>(
                List.of(product()), new PageMeta(0, 20, 1, 1, false)));
        when(catalogApi.findPublicProductBySlug("ao-tweed-greige")).thenReturn(java.util.Optional.empty());
        when(voucherApi.listActiveVouchers()).thenThrow(new RuntimeException("voucher db down"));

        VoiceCatalogContextService service = new VoiceCatalogContextService(catalogApi, voucherApi);
        String context = service.buildCatalogContext("1023");

        assertThat(context).contains("[slug: ao-tweed-greige]");
        assertThat(context).doesNotContain("Mã giảm giá đang hoạt động");
    }

    @Test
    void buildCatalogContext_noVoucherApi_omitsVoucherSection() {
        CatalogApi catalogApi = mock(CatalogApi.class);
        when(catalogApi.listAdminProducts(any())).thenReturn(new PageResponse<>(
                List.of(product()), new PageMeta(0, 20, 1, 1, false)));
        when(catalogApi.findPublicProductBySlug("ao-tweed-greige")).thenReturn(java.util.Optional.empty());

        VoiceCatalogContextService service = new VoiceCatalogContextService(catalogApi);
        String context = service.buildCatalogContext("1023");

        assertThat(context).contains("[slug: ao-tweed-greige]");
        assertThat(context).doesNotContain("Mã giảm giá");
    }
}
