package com.snidel.store.voice.service;

import com.snidel.store.catalog.api.CatalogApi;
import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.dto.response.ProductDetailResponse;
import com.snidel.store.catalog.dto.response.ProductSummaryResponse;
import com.snidel.store.catalog.dto.response.ProductVariantResponse;
import com.snidel.store.shared.dto.PageMeta;
import com.snidel.store.shared.dto.PageResponse;
import com.snidel.store.voucher.api.VoucherApi;
import com.snidel.store.voucher.api.VoucherSummary;
import com.snidel.store.voucher.domain.DiscountType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class VoiceCatalogContextServiceTest {

    private static ProductSummaryResponse product(long id, String name, String slug, String edition) {
        return new ProductSummaryResponse(
                id, name, slug, "Áo", edition, null,
                new BigDecimal("1000000"), "https://example.com/img.jpg", true, CatalogStatus.ACTIVE);
    }

    private static ProductVariantResponse variant(long id, String color, String size, int stock, CatalogStatus status) {
        return new ProductVariantResponse(
                id, "SKU-" + id, color, "#FFFFFF", size,
                new BigDecimal("1000000"), null, stock, status);
    }

    private static ProductDetailResponse detail(String slug, List<ProductVariantResponse> variants) {
        return new ProductDetailResponse(
                1L, "Áo tweed", slug, null, "1023", null, null, null,
                new BigDecimal("1000000"), CatalogStatus.ACTIVE, variants, List.of());
    }

    @Test
    void buildSnapshot_includesSlugAndInStockVariants() {
        CatalogApi catalogApi = mock(CatalogApi.class);
        ProductSummaryResponse tweed = product(11L, "Áo tweed greige", "ao-tweed-greige", "1023");
        when(catalogApi.listAdminProducts(any())).thenReturn(new PageResponse<>(
                List.of(tweed), new PageMeta(0, 20, 1, 1, false)));
        when(catalogApi.findPublicProductBySlug("ao-tweed-greige")).thenReturn(Optional.of(detail(
                "ao-tweed-greige",
                List.of(
                        variant(101L, "Greige", "M", 5, CatalogStatus.ACTIVE),
                        variant(102L, "Ivory", "S", 0, CatalogStatus.ACTIVE),
                        variant(103L, "Black", "L", 3, CatalogStatus.HIDDEN)
                ))));

        VoiceCatalogContextService service = new VoiceCatalogContextService(catalogApi);
        VoiceCatalogContextService.CatalogSnapshot snapshot = service.buildCatalogSnapshot("1023");

        assertThat(snapshot.promptContext()).contains("[slug: ao-tweed-greige]");
        assertThat(snapshot.promptContext()).contains("Greige/M (id=101, tồn=5)");
        assertThat(snapshot.promptContext())
                .contains("Ivory/S [HẾT HÀNG - hỗ trợ Restock Alert trên trang sản phẩm]");
        assertThat(snapshot.promptContext()).doesNotContain("Black/L");
        assertThat(snapshot.productsBySlug()).containsKey("ao-tweed-greige");
        assertThat(snapshot.variantsBySlug().get("ao-tweed-greige")).hasSize(2);
        assertThat(service.buildCatalogContext("1023")).isEqualTo(snapshot.promptContext());
    }

    @Test
    void buildSnapshot_detailFailureDoesNotBreakTurn() {
        CatalogApi catalogApi = mock(CatalogApi.class);
        ProductSummaryResponse tweed = product(11L, "Áo tweed greige", "ao-tweed-greige", "1023");
        when(catalogApi.listAdminProducts(any())).thenReturn(new PageResponse<>(
                List.of(tweed), new PageMeta(0, 20, 1, 1, false)));
        when(catalogApi.findPublicProductBySlug("ao-tweed-greige"))
                .thenThrow(new RuntimeException("detail unavailable"));

        VoiceCatalogContextService service = new VoiceCatalogContextService(catalogApi);
        VoiceCatalogContextService.CatalogSnapshot snapshot = service.buildCatalogSnapshot("1023");

        assertThat(snapshot.promptContext()).contains("[slug: ao-tweed-greige]");
        assertThat(snapshot.promptContext()).contains("Áo tweed greige");
        assertThat(snapshot.productsBySlug()).containsKey("ao-tweed-greige");
        assertThat(snapshot.variantsBySlug().get("ao-tweed-greige")).isEmpty();
    }

    @Test
    void buildSnapshot_skipsBlankSlugProductsInMaps() {
        CatalogApi catalogApi = mock(CatalogApi.class);
        ProductSummaryResponse blankSlug = product(12L, "Áo không slug", "  ", "1023");
        when(catalogApi.listAdminProducts(any())).thenReturn(new PageResponse<>(
                List.of(blankSlug), new PageMeta(0, 20, 1, 1, false)));

        VoiceCatalogContextService service = new VoiceCatalogContextService(catalogApi);
        VoiceCatalogContextService.CatalogSnapshot snapshot = service.buildCatalogSnapshot("1023");

        assertThat(snapshot.productsBySlug()).isEmpty();
        assertThat(snapshot.variantsBySlug()).isEmpty();
        assertThat(snapshot.promptContext()).contains("Hướng dẫn bảo quản theo chất liệu");
    }

    @Test
    void bestVoucherHint_picksHighestDiscountAndReportsShortfall() {
        CatalogApi catalogApi = mock(CatalogApi.class);
        VoucherApi voucherApi = mock(VoucherApi.class);
        when(voucherApi.listActiveVouchers()).thenReturn(List.of(
                new VoucherSummary("WELCOME10", "Giảm 10%", DiscountType.PERCENT,
                        new BigDecimal("10"), new BigDecimal("300000"), BigDecimal.ZERO),
                new VoucherSummary("SNIDEL200", "Giảm 200k", DiscountType.FIXED,
                        new BigDecimal("200000"), null, new BigDecimal("2000000")),
                new VoucherSummary("SNIDEL500", "Giảm 500k", DiscountType.FIXED,
                        new BigDecimal("500000"), null, new BigDecimal("2000000")),
                new VoucherSummary("FREESHIP", "Freeship", DiscountType.FREESHIP,
                        BigDecimal.ZERO, null, new BigDecimal("1000000"))
        ));
        VoiceCatalogContextService service = new VoiceCatalogContextService(catalogApi, voucherApi);

        String under2m = service.bestVoucherHint(new BigDecimal("1500000"));
        assertThat(under2m).contains("WELCOME10");
        assertThat(under2m).contains("SNIDEL200 thiếu 500.000 VND");

        String over2m = service.bestVoucherHint(new BigDecimal("2500000"));
        assertThat(over2m).contains("SNIDEL500").doesNotContain("thiếu");

        assertThat(service.bestVoucherHint(new BigDecimal("500000")))
                .contains("WELCOME10")
                .contains("SNIDEL200 thiếu 1.500.000 VND");

        String general = service.bestVoucherHint(null);
        assertThat(general).contains("Cách chọn voucher tốt nhất")
                .doesNotContain("Gợi ý voucher tốt nhất cho đơn");
    }

    @Test
    void bestVoucherHint_emptyWithoutVoucherApiOrActiveVouchers() {
        CatalogApi catalogApi = mock(CatalogApi.class);
        assertThat(new VoiceCatalogContextService(catalogApi).bestVoucherHint(new BigDecimal("1000000")))
                .isEmpty();
        VoucherApi voucherApi = mock(VoucherApi.class);
        when(voucherApi.listActiveVouchers()).thenReturn(List.of());
        assertThat(new VoiceCatalogContextService(catalogApi, voucherApi)
                .bestVoucherHint(new BigDecimal("1000000"))).isEmpty();
    }

    @Test
    void buildSnapshot_appendsBestVoucherHintToContext() {
        CatalogApi catalogApi = mock(CatalogApi.class);
        when(catalogApi.listAdminProducts(any())).thenReturn(new PageResponse<>(
                List.of(), new PageMeta(0, 20, 0, 0, false)));
        VoucherApi voucherApi = mock(VoucherApi.class);
        when(voucherApi.listActiveVouchers()).thenReturn(List.of(
                new VoucherSummary("WELCOME10", "Giảm 10%", DiscountType.PERCENT,
                        new BigDecimal("10"), new BigDecimal("300000"), BigDecimal.ZERO)));
        VoiceCatalogContextService service = new VoiceCatalogContextService(catalogApi, voucherApi);

        assertThat(service.buildCatalogContext("1023"))
                .contains("WELCOME10")
                .contains("Cách chọn voucher tốt nhất");
    }

    @Test
    void buildSnapshot_appendsCareGuideSection() {
        CatalogApi catalogApi = mock(CatalogApi.class);
        ProductSummaryResponse tweed = product(11L, "Áo tweed greige", "ao-tweed-greige", "1023");
        when(catalogApi.listAdminProducts(any())).thenReturn(new PageResponse<>(
                List.of(tweed), new PageMeta(0, 20, 1, 1, false)));
        when(catalogApi.findPublicProductBySlug("ao-tweed-greige")).thenReturn(Optional.of(detail(
                "ao-tweed-greige",
                List.of(variant(101L, "Greige", "M", 5, CatalogStatus.ACTIVE)))));

        VoiceCatalogContextService service = new VoiceCatalogContextService(catalogApi);
        String context = service.buildCatalogContext("1023");

        assertThat(context).contains("Hướng dẫn bảo quản theo chất liệu");
        assertThat(context).contains("Tweed:");
        assertThat(context).contains("Len / wool / knit / cardigan / teddy:");
        assertThat(context).contains("Dạ / coat / trench:");
        assertThat(context).contains("Da / suede / boots / túi da:");
        assertThat(context).contains("Cotton / tổng hợp (mặc định):");
    }
}
