package com.snidel.store.voice.service;

import com.snidel.store.catalog.api.CatalogApi;
import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.dto.response.ProductDetailResponse;
import com.snidel.store.catalog.dto.response.ProductSummaryResponse;
import com.snidel.store.catalog.dto.response.ProductVariantResponse;
import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.order.entity.Order;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.payment.api.PaymentStatus;
import com.snidel.store.shared.dto.PageMeta;
import com.snidel.store.shared.dto.PageResponse;
import com.snidel.store.voucher.api.VoucherApi;
import com.snidel.store.voucher.api.VoucherSummary;
import com.snidel.store.voucher.domain.DiscountType;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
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

    private static Order order(
            long id,
            String orderCode,
            OrderStatus status,
            PaymentStatus paymentStatus,
            Instant createdAt
    ) {
        Order order = Order.builder()
                .orderCode(orderCode)
                .userId(7L)
                .guestEmail("secret@example.com")
                .guestPhone("0909123456")
                .status(status)
                .paymentStatus(paymentStatus)
                .recipientName("Nguyễn Văn Bí Mật")
                .recipientPhone("0909123456")
                .shippingAddressSnapshot("123 Đường Bí Mật, Quận 1")
                .build();
        order.setId(id);
        order.setCreatedAt(createdAt);
        return order;
    }

    @Test
    void buildRecentOrderStatusContext_includesOnlySafeFieldsAndNoPii() {
        CatalogApi catalogApi = mock(CatalogApi.class);
        OrderRepository orderRepository = mock(OrderRepository.class);
        Order newest = order(202L, "ORD-2002", OrderStatus.PENDING, PaymentStatus.UNPAID,
                Instant.parse("2026-12-24T03:30:00Z"));
        Order older = order(201L, "ORD-2001", OrderStatus.SHIPPING, PaymentStatus.PAID,
                Instant.parse("2026-12-23T03:30:00Z"));
        when(orderRepository.findByUserIdOrderByCreatedAtDesc(eq(7L), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(newest, older), PageRequest.of(0, 2), 2));

        VoiceCatalogContextService service =
                new VoiceCatalogContextService(catalogApi, null, null, orderRepository);
        String context = service.buildRecentOrderStatusContext(7L);

        assertThat(context).contains("ORD-2002", "ORD-2001");
        assertThat(context).contains("PENDING", "SHIPPING");
        assertThat(context).contains("UNPAID", "PAID");
        assertThat(context).contains("24/12/2026", "23/12/2026");
        assertThat(context).doesNotContain("10:30", "03:30");
        assertThat(context).doesNotContain("Nguyễn Văn Bí Mật");
        assertThat(context).doesNotContain("0909123456");
        assertThat(context).doesNotContain("secret@example.com");
        assertThat(context).doesNotContain("123 Đường Bí Mật");
    }

    @Test
    void buildRecentOrderStatusContext_guestOrNoRepositoryReturnsEmpty() {
        CatalogApi catalogApi = mock(CatalogApi.class);
        OrderRepository orderRepository = mock(OrderRepository.class);
        VoiceCatalogContextService serviceWithRepo =
                new VoiceCatalogContextService(catalogApi, null, null, orderRepository);
        VoiceCatalogContextService serviceWithoutRepo = new VoiceCatalogContextService(catalogApi);

        assertThat(serviceWithRepo.buildRecentOrderStatusContext(null)).isEmpty();
        assertThat(serviceWithoutRepo.buildRecentOrderStatusContext(7L)).isEmpty();
        verify(orderRepository, never()).findByUserIdOrderByCreatedAtDesc(any(), any());
    }

    @Test
    void buildRecentOrderStatusContext_guidesAddressChangeOnlyForPendingOrConfirmed() {
        CatalogApi catalogApi = mock(CatalogApi.class);
        OrderRepository orderRepository = mock(OrderRepository.class);
        Order pending = order(301L, "ORD-3001", OrderStatus.PENDING, PaymentStatus.UNPAID,
                Instant.parse("2026-12-24T03:30:00Z"));
        Order confirmed = order(302L, "ORD-3002", OrderStatus.CONFIRMED, PaymentStatus.UNPAID,
                Instant.parse("2026-12-23T03:30:00Z"));
        when(orderRepository.findByUserIdOrderByCreatedAtDesc(eq(7L), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(pending, confirmed), PageRequest.of(0, 2), 2));

        VoiceCatalogContextService service =
                new VoiceCatalogContextService(catalogApi, null, null, orderRepository);
        String context = service.buildRecentOrderStatusContext(7L);

        assertThat(context).contains("PENDING hoặc CONFIRMED");
        assertThat(context).contains("đổi địa chỉ giao hàng trong trang /account");
        assertThat(context).contains("SHIPPING", "COMPLETED");
        assertThat(context).contains("không đổi địa chỉ được");
    }

    @Test
    void buildRecentOrderStatusContext_limitsToTwoMostRecentOrders() {
        CatalogApi catalogApi = mock(CatalogApi.class);
        OrderRepository orderRepository = mock(OrderRepository.class);
        Order first = order(402L, "ORD-4002", OrderStatus.PENDING, PaymentStatus.UNPAID,
                Instant.parse("2026-12-24T03:30:00Z"));
        Order second = order(401L, "ORD-4001", OrderStatus.CONFIRMED, PaymentStatus.UNPAID,
                Instant.parse("2026-12-23T03:30:00Z"));
        Order third = order(400L, "ORD-4000", OrderStatus.COMPLETED, PaymentStatus.PAID,
                Instant.parse("2026-12-22T03:30:00Z"));
        when(orderRepository.findByUserIdOrderByCreatedAtDesc(eq(7L), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(first, second, third), PageRequest.of(0, 2), 3));

        VoiceCatalogContextService service =
                new VoiceCatalogContextService(catalogApi, null, null, orderRepository);
        String context = service.buildRecentOrderStatusContext(7L);

        assertThat(context).contains("ORD-4002", "ORD-4001");
        assertThat(context).doesNotContain("ORD-4000");
        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(orderRepository).findByUserIdOrderByCreatedAtDesc(eq(7L), pageableCaptor.capture());
        assertThat(pageableCaptor.getValue().getPageSize()).isEqualTo(2);
        assertThat(pageableCaptor.getValue().getPageNumber()).isZero();
    }

    @Test
    void buildRecentOrderStatusContext_repositoryFailureReturnsEmpty() {
        CatalogApi catalogApi = mock(CatalogApi.class);
        OrderRepository orderRepository = mock(OrderRepository.class);
        when(orderRepository.findByUserIdOrderByCreatedAtDesc(eq(7L), any(Pageable.class)))
                .thenThrow(new RuntimeException("db unavailable"));

        VoiceCatalogContextService service =
                new VoiceCatalogContextService(catalogApi, null, null, orderRepository);

        assertThat(service.buildRecentOrderStatusContext(7L)).isEmpty();
    }
}
