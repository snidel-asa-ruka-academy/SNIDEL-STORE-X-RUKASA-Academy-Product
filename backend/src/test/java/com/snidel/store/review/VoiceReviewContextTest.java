package com.snidel.store.review;

import com.snidel.store.catalog.api.CatalogApi;
import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.dto.response.ProductSummaryResponse;
import com.snidel.store.review.api.ReviewApi;
import com.snidel.store.shared.dto.PageMeta;
import com.snidel.store.shared.dto.PageResponse;
import com.snidel.store.voice.service.VoiceCatalogContextService;
import com.snidel.store.voucher.api.VoucherApi;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class VoiceReviewContextTest {

    private static ProductSummaryResponse product() {
        return new ProductSummaryResponse(
                11L, "Áo tweed greige", "ao-tweed-greige", "Áo", "1023", null,
                new BigDecimal("1000000"), "https://example.com/img.jpg", true, CatalogStatus.ACTIVE);
    }

    @Test
    void buildCatalogContext_appendsRealReviewAndFitSummary() {
        CatalogApi catalogApi = mock(CatalogApi.class);
        ReviewApi reviewApi = mock(ReviewApi.class);
        when(catalogApi.listAdminProducts(any())).thenReturn(new PageResponse<>(
                List.of(product()), new PageMeta(0, 20, 1, 1, false)));
        when(catalogApi.findPublicProductBySlug("ao-tweed-greige")).thenReturn(Optional.empty());
        when(reviewApi.buildSummaryTexts(any())).thenReturn(Map.of(
                "ao-tweed-greige",
                "Đánh giá thật: 3 lượt, 4.7/5 sao, 2/3 chuẩn size, 1/3 chạy nhỏ."
        ));

        VoiceCatalogContextService service =
                new VoiceCatalogContextService(catalogApi, (VoucherApi) null, reviewApi);
        String context = service.buildCatalogContext("1023");

        assertThat(context).contains("[slug: ao-tweed-greige]");
        assertThat(context).contains("Đánh giá thật: 3 lượt, 4.7/5 sao, 2/3 chuẩn size, 1/3 chạy nhỏ.");
    }

    @Test
    void buildCatalogContext_reviewFailureDoesNotBreakContext() {
        CatalogApi catalogApi = mock(CatalogApi.class);
        ReviewApi reviewApi = mock(ReviewApi.class);
        when(catalogApi.listAdminProducts(any())).thenReturn(new PageResponse<>(
                List.of(product()), new PageMeta(0, 20, 1, 1, false)));
        when(catalogApi.findPublicProductBySlug("ao-tweed-greige")).thenReturn(Optional.empty());
        when(reviewApi.buildSummaryTexts(any())).thenThrow(new RuntimeException("review db down"));

        VoiceCatalogContextService service =
                new VoiceCatalogContextService(catalogApi, (VoucherApi) null, reviewApi);
        String context = service.buildCatalogContext("1023");

        assertThat(context).contains("[slug: ao-tweed-greige]");
        assertThat(context).doesNotContain("Đánh giá thật");
    }

    @Test
    void buildCatalogContext_withoutReviewApi_omitsReviewSection() {
        CatalogApi catalogApi = mock(CatalogApi.class);
        when(catalogApi.listAdminProducts(any())).thenReturn(new PageResponse<>(
                List.of(product()), new PageMeta(0, 20, 1, 1, false)));
        when(catalogApi.findPublicProductBySlug("ao-tweed-greige")).thenReturn(Optional.empty());

        VoiceCatalogContextService service = new VoiceCatalogContextService(catalogApi);
        String context = service.buildCatalogContext("1023");

        assertThat(context).contains("[slug: ao-tweed-greige]");
        assertThat(context).doesNotContain("Đánh giá thật");
    }
}
