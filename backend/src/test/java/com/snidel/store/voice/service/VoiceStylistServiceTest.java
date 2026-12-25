package com.snidel.store.voice.service;

import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.dto.response.ProductSummaryResponse;
import com.snidel.store.catalog.dto.response.ProductVariantResponse;
import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.order.entity.Order;
import com.snidel.store.order.entity.OrderItem;
import com.snidel.store.order.repository.OrderItemRepository;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.voice.client.ElevenLabsTtsClient;
import com.snidel.store.voice.client.GeminiLlmClient;
import com.snidel.store.voice.client.SttFallbackOrchestrator;
import com.snidel.store.voice.dto.VoiceComparisonCard;
import com.snidel.store.voice.dto.VoiceOutfitCard;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VoiceStylistServiceTest {

    private static ProductSummaryResponse product(long id, String name, String slug) {
        return new ProductSummaryResponse(
                id, name, slug, "Áo", "1023", null,
                new BigDecimal("3490000"), "https://example.com/" + slug + ".jpg", true, CatalogStatus.ACTIVE);
    }

    private static ProductVariantResponse variant(long id, String color, String size, int stock) {
        return new ProductVariantResponse(
                id, "SKU-" + id, color, "#B8B2A7", size,
                new BigDecimal("3490000"), null, stock, CatalogStatus.ACTIVE);
    }

    private SttFallbackOrchestrator stt;
    private GeminiLlmClient llm;
    private ElevenLabsTtsClient tts;
    private VoiceCatalogContextService catalogContext;
    private OrderRepository orderRepository;
    private OrderItemRepository orderItemRepository;
    private IdentityApi identityApi;
    private VoiceStylistService service;

    private StreamingResponseBody fakeMp3() {
        return outputStream -> outputStream.write(new byte[]{0x49, 0x44, 0x33});
    }

    @BeforeEach
    void setUp() {
        stt = mock(SttFallbackOrchestrator.class);
        llm = mock(GeminiLlmClient.class);
        tts = mock(ElevenLabsTtsClient.class);
        catalogContext = mock(VoiceCatalogContextService.class);
        orderRepository = mock(OrderRepository.class);
        orderItemRepository = mock(OrderItemRepository.class);
        identityApi = mock(IdentityApi.class);
        service = new VoiceStylistService(
                stt, llm, tts, catalogContext, orderRepository, orderItemRepository, identityApi);
        when(tts.synthesize(any())).thenReturn(fakeMp3());
    }

    private VoiceCatalogContextService.CatalogSnapshot snapshot(
            Map<String, ProductSummaryResponse> products,
            Map<String, List<ProductVariantResponse>> variants
    ) {
        return new VoiceCatalogContextService.CatalogSnapshot("catalog", products, variants);
    }

    private void stubLlm(GeminiLlmClient.LlmVoiceResult result) {
        when(llm.chatStructured(any(), any(), any(), any())).thenReturn(result);
    }

    @Test
    void processText_hallucinatedSlugRejected() {
        ProductSummaryResponse tweed = product(11L, "Áo tweed greige", "ao-tweed-greige");
        when(catalogContext.buildCatalogSnapshot(any())).thenReturn(snapshot(
                Map.of("ao-tweed-greige", tweed),
                Map.of("ao-tweed-greige", List.of(variant(101L, "Greige", "M", 5)))));
        stubLlm(new GeminiLlmClient.LlmVoiceResult(
                "Mình gợi ý áo khác cho bạn nhé.",
                List.of("san-pham-bi-bia-999"),
                new GeminiLlmClient.VoiceActionIntent("OPEN_PRODUCT", "san-pham-bi-bia-999", null, null, null, null)));

        VoiceStylistService.VoiceTurnResult result = service.processText("Gợi ý cho mình", List.of(), "1023");

        assertThat(result.products()).isEmpty();
        assertThat(result.action()).isNull();
    }

    @Test
    void processText_addToCartExactVariantAndCard() {
        ProductSummaryResponse tweed = product(11L, "Áo tweed greige", "ao-tweed-greige");
        when(catalogContext.buildCatalogSnapshot(any())).thenReturn(snapshot(
                Map.of("ao-tweed-greige", tweed),
                Map.of("ao-tweed-greige", List.of(
                        variant(101L, "Greige", "M", 5),
                        variant(102L, "Ivory", "M", 3)))));
        stubLlm(new GeminiLlmClient.LlmVoiceResult(
                "Mình thêm Áo tweed greige màu Greige size M vào giỏ rồi ạ.",
                List.of("ao-tweed-greige"),
                new GeminiLlmClient.VoiceActionIntent("ADD_TO_CART", "ao-tweed-greige", 101L, "Greige", "M", 2)));

        VoiceStylistService.VoiceTurnResult result = service.processText("Thêm cho mình", List.of(), "1023");

        assertThat(result.products()).extracting(c -> c.slug()).containsExactly("ao-tweed-greige");
        assertThat(result.action()).isNotNull();
        assertThat(result.action().type()).isEqualTo("ADD_TO_CART");
        assertThat(result.action().variantId()).isEqualTo(101L);
        assertThat(result.action().quantity()).isEqualTo(2);
        assertThat(result.action().availableStock()).isEqualTo(5);
    }

    @Test
    void processText_addToCartUniqueByColorAndSize() {
        ProductSummaryResponse tweed = product(11L, "Áo tweed greige", "ao-tweed-greige");
        when(catalogContext.buildCatalogSnapshot(any())).thenReturn(snapshot(
                Map.of("ao-tweed-greige", tweed),
                Map.of("ao-tweed-greige", List.of(
                        variant(101L, "Greige", "M", 5),
                        variant(102L, "Ivory", "M", 3),
                        variant(103L, "Greige", "S", 0)))));
        stubLlm(new GeminiLlmClient.LlmVoiceResult(
                "Mình thêm Áo tweed greige màu Greige size M vào giỏ rồi ạ.",
                List.of(),
                new GeminiLlmClient.VoiceActionIntent("ADD_TO_CART", "ao-tweed-greige", null, "Greige", "M", null)));

        VoiceStylistService.VoiceTurnResult result = service.processText("Thêm cho mình", List.of(), "1023");

        assertThat(result.action()).isNotNull();
        assertThat(result.action().type()).isEqualTo("ADD_TO_CART");
        assertThat(result.action().variantId()).isEqualTo(101L);
        assertThat(result.action().quantity()).isEqualTo(1);
        assertThat(result.products()).extracting(c -> c.slug()).containsExactly("ao-tweed-greige");
    }

    @Test
    void processText_addToCartAmbiguousSizeDowngradesToOpenProduct() {
        ProductSummaryResponse tweed = product(11L, "Áo tweed greige", "ao-tweed-greige");
        when(catalogContext.buildCatalogSnapshot(any())).thenReturn(snapshot(
                Map.of("ao-tweed-greige", tweed),
                Map.of("ao-tweed-greige", List.of(
                        variant(101L, "Greige", "M", 5),
                        variant(102L, "Ivory", "M", 3)))));
        stubLlm(new GeminiLlmClient.LlmVoiceResult(
                "Bạn xem Áo tweed greige size M giúp mình nhé.",
                List.of("ao-tweed-greige"),
                new GeminiLlmClient.VoiceActionIntent("ADD_TO_CART", "ao-tweed-greige", null, null, "M", null)));

        VoiceStylistService.VoiceTurnResult result = service.processText("Mua size M", List.of(), "1023");

        assertThat(result.action()).isNotNull();
        assertThat(result.action().type()).isEqualTo("OPEN_PRODUCT");
        assertThat(result.action().slug()).isEqualTo("ao-tweed-greige");
        assertThat(result.action().variantId()).isNull();
    }

    @Test
    void processText_addToCartOutOfStockDowngradesToOpenProduct() {
        ProductSummaryResponse tweed = product(11L, "Áo tweed greige", "ao-tweed-greige");
        when(catalogContext.buildCatalogSnapshot(any())).thenReturn(snapshot(
                Map.of("ao-tweed-greige", tweed),
                Map.of("ao-tweed-greige", List.of(variant(101L, "Greige", "M", 0)))));
        stubLlm(new GeminiLlmClient.LlmVoiceResult(
                "Bạn xem Áo tweed greige giúp mình nhé.",
                List.of(),
                new GeminiLlmClient.VoiceActionIntent("ADD_TO_CART", "ao-tweed-greige", 101L, "Greige", "M", 1)));

        VoiceStylistService.VoiceTurnResult result = service.processText("Mua áo này", List.of(), "1023");

        assertThat(result.action()).isNotNull();
        assertThat(result.action().type()).isEqualTo("OPEN_PRODUCT");
        assertThat(result.products()).extracting(c -> c.slug()).containsExactly("ao-tweed-greige");
    }

    @Test
    void processText_actionProductPrependedToCards() {
        ProductSummaryResponse tweed = product(11L, "Áo tweed greige", "ao-tweed-greige");
        ProductSummaryResponse vay = product(12L, "Váy hoa nhí", "vay-hoa-nhi");
        when(catalogContext.buildCatalogSnapshot(any())).thenReturn(snapshot(
                Map.of("ao-tweed-greige", tweed, "vay-hoa-nhi", vay),
                Map.of("ao-tweed-greige", List.of(variant(101L, "Greige", "M", 5)))));
        stubLlm(new GeminiLlmClient.LlmVoiceResult(
                "Bạn xem Váy hoa nhí và Áo tweed greige giúp mình nhé.",
                List.of("vay-hoa-nhi"),
                new GeminiLlmClient.VoiceActionIntent("OPEN_PRODUCT", "ao-tweed-greige", null, null, null, null)));

        VoiceStylistService.VoiceTurnResult result = service.processText("Mở áo tweed", List.of(), "1023");

        assertThat(result.products()).extracting(c -> c.slug())
                .containsExactly("ao-tweed-greige", "vay-hoa-nhi");
        assertThat(result.action().type()).isEqualTo("OPEN_PRODUCT");
    }

    @Test
    void processText_keepsUpToSixRecommendedCards() {
        Map<String, ProductSummaryResponse> products = new LinkedHashMap<>();
        List<String> slugs = List.of("ao-1", "ao-2", "vay-3", "vay-4", "tui-5", "giay-6");
        for (int i = 0; i < slugs.size(); i++) {
            String slug = slugs.get(i);
            products.put(slug, product(i + 1L, "Món " + slug, slug));
        }
        when(catalogContext.buildCatalogSnapshot(any())).thenReturn(snapshot(products, Map.of()));
        stubLlm(new GeminiLlmClient.LlmVoiceResult(
                "Mình gợi ý sáu món trong bộ sưu tập để bạn xem nhé.",
                slugs,
                null));

        VoiceStylistService.VoiceTurnResult result = service.processText("Gợi ý cả bộ sưu tập", List.of(), "1023");

        assertThat(result.products()).extracting(c -> c.slug()).containsExactlyElementsOf(slugs);
    }

    @Test
    void processText_actionProductPrependedWithinSixCardCap() {
        Map<String, ProductSummaryResponse> products = new LinkedHashMap<>();
        List<String> slugs = List.of("ao-1", "vay-2", "vay-3", "tui-4", "giay-5", "chan-vay-6");
        for (int i = 0; i < slugs.size(); i++) {
            String slug = slugs.get(i);
            products.put(slug, product(i + 1L, "Món " + slug, slug));
        }
        when(catalogContext.buildCatalogSnapshot(any())).thenReturn(snapshot(products, Map.of()));
        stubLlm(new GeminiLlmClient.LlmVoiceResult(
                "Bạn xem chân váy sáu giúp mình nhé.",
                List.of("ao-1", "vay-2", "vay-3", "tui-4", "giay-5"),
                new GeminiLlmClient.VoiceActionIntent("OPEN_PRODUCT", "chan-vay-6", null, null, null, null)));

        VoiceStylistService.VoiceTurnResult result = service.processText("Mở chân váy", List.of(), "1201");

        assertThat(result.products()).extracting(c -> c.slug())
                .containsExactly("chan-vay-6", "ao-1", "vay-2", "vay-3", "tui-4", "giay-5");
    }

    @Test
    void processAudio_usesStructuredFlowAndProvider() {
        ProductSummaryResponse tweed = product(11L, "Áo tweed greige", "ao-tweed-greige");
        when(catalogContext.buildCatalogSnapshot(any())).thenReturn(snapshot(
                Map.of("ao-tweed-greige", tweed), Map.of()));
        when(stt.transcribe(any(), eq("audio/webm")))
                .thenReturn(new SttFallbackOrchestrator.SttResult("Cho mình xem áo tweed", "deepgram"));
        stubLlm(new GeminiLlmClient.LlmVoiceResult(
                "Áo tweed greige đang còn hàng ạ.", List.of("ao-tweed-greige"), null));

        VoiceStylistService.VoiceTurnResult result = service.processAudio(
                new byte[]{1, 2, 3}, "audio/webm", List.of(), "1023");

        assertThat(result.sttProvider()).isEqualTo("deepgram");
        assertThat(result.products()).extracting(c -> c.slug()).containsExactly("ao-tweed-greige");
        assertThat(result.action()).isNull();
    }

    @Test
    void processText_outfitValidatedAgainstSnapshotAndInStockVariantsOnly() {
        ProductSummaryResponse tweed = product(11L, "Áo tweed greige", "ao-tweed-greige");
        ProductSummaryResponse vay = product(12L, "Váy hoa nhí", "vay-hoa-nhi");
        when(catalogContext.buildCatalogSnapshot(any())).thenReturn(snapshot(
                Map.of("ao-tweed-greige", tweed, "vay-hoa-nhi", vay),
                Map.of(
                        "ao-tweed-greige", List.of(
                                variant(101L, "Greige", "M", 5),
                                variant(102L, "Ivory", "S", 0),
                                variant(103L, "Black", "L", 3)),
                        "vay-hoa-nhi", List.of(variant(201L, "Ivory", "M", 4)))));
        GeminiLlmClient.OutfitIntent outfit = new GeminiLlmClient.OutfitIntent(
                "Set thanh lịch", "Tông màu hài hòa",
                List.of("ao-tweed-greige", "vay-hoa-nhi", "slug-bia-999"), "M");
        stubLlm(new GeminiLlmClient.LlmVoiceResult(
                "Mình gợi ý set áo tweed cùng váy hoa nhí cho bạn nhé.",
                List.of("ao-tweed-greige", "vay-hoa-nhi"),
                null,
                "M",
                outfit));

        VoiceStylistService.VoiceTurnResult result = service.processText("Gợi ý phối đồ giúp mình", List.of(), "1023");

        VoiceOutfitCard card = result.outfit();
        assertThat(card).isNotNull();
        assertThat(card.title()).isEqualTo("Set thanh lịch");
        assertThat(card.reason()).isEqualTo("Tông màu hài hòa");
        assertThat(card.items()).extracting(VoiceOutfitCard.Item::slug)
                .containsExactly("ao-tweed-greige", "vay-hoa-nhi");
        VoiceOutfitCard.Item first = card.items().get(0);
        assertThat(first.productId()).isEqualTo(11L);
        assertThat(first.basePrice()).isEqualByComparingTo(new BigDecimal("3490000"));
        assertThat(first.selectedVariantId()).isEqualTo(101L);
        assertThat(first.variants()).extracting(VoiceOutfitCard.Variant::variantId)
                .containsExactly(101L, 103L);
        assertThat(first.variants()).allMatch(v -> v.stock() > 0);
        VoiceOutfitCard.Item second = card.items().get(1);
        assertThat(second.selectedVariantId()).isEqualTo(201L);
        assertThat(second.variants()).hasSize(1);
    }

    @Test
    void processText_outfitWithFewerThanTwoValidSlugsOmitted() {
        ProductSummaryResponse tweed = product(11L, "Áo tweed greige", "ao-tweed-greige");
        when(catalogContext.buildCatalogSnapshot(any())).thenReturn(snapshot(
                Map.of("ao-tweed-greige", tweed), Map.of()));
        stubLlm(new GeminiLlmClient.LlmVoiceResult(
                "Mình gợi ý set này nhé.",
                List.of(),
                null,
                "M",
                new GeminiLlmClient.OutfitIntent("Set", "Lý do",
                        List.of("ao-tweed-greige", "slug-bia-999"), "M")));

        VoiceStylistService.VoiceTurnResult result = service.processText("Phối đồ", List.of(), "1023");

        assertThat(result.outfit()).isNull();
    }

    @Test
    void processText_filterCatalogActionResolved() {
        ProductSummaryResponse tweed = product(11L, "Áo tweed greige", "ao-tweed-greige");
        when(catalogContext.buildCatalogSnapshot(any())).thenReturn(snapshot(
                Map.of("ao-tweed-greige", tweed), Map.of()));
        stubLlm(new GeminiLlmClient.LlmVoiceResult(
                "Mình lọc các món dưới 1.500.000 VND cho bạn nhé.",
                List.of("ao-tweed-greige"),
                new GeminiLlmClient.VoiceActionIntent(
                        "FILTER_CATALOG", null, null, null, "M", null,
                        "1023", "vay", new BigDecimal("1500000"), "basePrice,asc", "midi")));

        VoiceStylistService.VoiceTurnResult result = service.processText("Tìm váy dưới 1,5 triệu", List.of(), "1023");

        assertThat(result.action()).isNotNull();
        assertThat(result.action().type()).isEqualTo("FILTER_CATALOG");
        assertThat(result.action().slug()).isNull();
        assertThat(result.action().editionCode()).isEqualTo("1023");
        assertThat(result.action().categorySlug()).isEqualTo("vay");
        assertThat(result.action().maxPrice()).isEqualByComparingTo(new BigDecimal("1500000"));
        assertThat(result.action().size()).isEqualTo("M");
        assertThat(result.action().sort()).isEqualTo("basePrice,asc");
        assertThat(result.action().searchQuery()).isEqualTo("midi");
    }

    @Test
    void processText_authenticatedHistoryAppendsLastThreeItemsWithoutPii() {
        ProductSummaryResponse tweed = product(11L, "Áo tweed greige", "ao-tweed-greige");
        when(catalogContext.buildCatalogSnapshot(any())).thenReturn(snapshot(
                Map.of("ao-tweed-greige", tweed), Map.of()));
        when(identityApi.requireActiveUser("uid-1")).thenReturn(
                new AuthenticatedUser(7L, "uid-1", "secret@example.com", "Khách", "CUSTOMER", false));

        Order newOrder = Order.builder()
                .orderCode("ORD-NEW")
                .userId(7L)
                .guestEmail("secret@example.com")
                .guestPhone("0909123456")
                .status(OrderStatus.COMPLETED)
                .recipientName("Khách")
                .recipientPhone("0909123456")
                .shippingAddressSnapshot("123 Đường Bí Mật")
                .build();
        newOrder.setId(102L);
        Order oldOrder = Order.builder()
                .orderCode("ORD-OLD")
                .userId(7L)
                .guestEmail("secret@example.com")
                .guestPhone("0909123456")
                .status(OrderStatus.COMPLETED)
                .recipientName("Khách")
                .recipientPhone("0909123456")
                .shippingAddressSnapshot("123 Đường Bí Mật")
                .build();
        oldOrder.setId(101L);
        when(orderRepository.findByUserIdOrderByCreatedAtDesc(eq(7L), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(newOrder, oldOrder), PageRequest.of(0, 5), 2));

        OrderItem newItem1 = OrderItem.builder()
                .orderId(102L).productId(12L).variantId(201L)
                .productNameSnapshot("Váy hoa nhí").skuSnapshot("SKU-201")
                .colorSnapshot("Ivory").sizeSnapshot("S").unitPrice(new BigDecimal("2500000"))
                .quantity(1).lineTotal(new BigDecimal("2500000")).build();
        newItem1.setId(4L);
        OrderItem newItem2 = OrderItem.builder()
                .orderId(102L).productId(13L).variantId(301L)
                .productNameSnapshot("Túi da").skuSnapshot("SKU-301")
                .colorSnapshot("Brown").sizeSnapshot("M").unitPrice(new BigDecimal("1800000"))
                .quantity(1).lineTotal(new BigDecimal("1800000")).build();
        newItem2.setId(3L);
        OrderItem oldItem1 = OrderItem.builder()
                .orderId(101L).productId(11L).variantId(101L)
                .productNameSnapshot("Áo tweed greige").skuSnapshot("SKU-101")
                .colorSnapshot("Greige").sizeSnapshot("M").unitPrice(new BigDecimal("3490000"))
                .quantity(1).lineTotal(new BigDecimal("3490000")).build();
        oldItem1.setId(1L);
        OrderItem oldItem2 = OrderItem.builder()
                .orderId(101L).productId(14L).variantId(401L)
                .productNameSnapshot("Cardigan").skuSnapshot("SKU-401")
                .colorSnapshot("Cream").sizeSnapshot("L").unitPrice(new BigDecimal("2000000"))
                .quantity(1).lineTotal(new BigDecimal("2000000")).build();
        oldItem2.setId(2L);
        when(orderItemRepository.findByOrderIdIn(any())).thenReturn(List.of(
                oldItem2, newItem1, oldItem1, newItem2));
        when(llm.chatStructured(any(), any(), any(), any())).thenReturn(
                new GeminiLlmClient.LlmVoiceResult("Bạn tham khảo set này nhé.", List.of(), null));

        service.processText("Gợi ý theo gu của mình", List.of(), "1023", "uid-1");

        ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
        verify(llm).chatStructured(any(), any(), any(), promptCaptor.capture());
        String prompt = promptCaptor.getValue();
        assertThat(prompt).contains("Lịch sử mua hàng gần nhất");
        assertThat(prompt).contains("Váy hoa nhí (Ivory, S)");
        assertThat(prompt).contains("Túi da (Brown, M)");
        assertThat(prompt).contains("Áo tweed greige (Greige, M)");
        assertThat(prompt).doesNotContain("Cardigan");
        assertThat(prompt).doesNotContain("secret@example.com");
        assertThat(prompt).doesNotContain("0909123456");
        assertThat(prompt).doesNotContain("123 Đường Bí Mật");
    }

    @Test
    void processText_authenticatedAppendsSafeOrderStatusContext() {
        when(catalogContext.buildCatalogSnapshot(any())).thenReturn(snapshot(Map.of(), Map.of()));
        when(identityApi.requireActiveUser("uid-1")).thenReturn(
                new AuthenticatedUser(7L, "uid-1", "secret@example.com", "Khách", "CUSTOMER", false));
        when(catalogContext.buildRecentOrderStatusContext(7L)).thenReturn(
                "\n\nTrạng thái đơn hàng gần nhất của khách: - Mã đơn ORD-1 | Trạng thái: PENDING | Thanh toán: UNPAID | Ngày tạo: 24/12/2026");
        stubLlm(new GeminiLlmClient.LlmVoiceResult("Đơn của bạn đang chờ xử lý ạ.", List.of(), null));

        service.processText("Đơn gần nhất của mình đang tới đâu rồi?", List.of(), "1023", "uid-1");

        ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
        verify(llm).chatStructured(any(), any(), any(), promptCaptor.capture());
        String prompt = promptCaptor.getValue();
        assertThat(prompt).contains("Trạng thái đơn hàng gần nhất");
        assertThat(prompt).contains("ORD-1");
        verify(catalogContext).buildRecentOrderStatusContext(7L);
    }

    @Test
    void processText_guestDoesNotLoadOrderStatusContext() {
        when(catalogContext.buildCatalogSnapshot(any())).thenReturn(snapshot(Map.of(), Map.of()));
        stubLlm(new GeminiLlmClient.LlmVoiceResult("Mời bạn đăng nhập để xem đơn ạ.", List.of(), null));

        service.processText("Đơn của mình đang tới đâu rồi?", List.of(), "1023");

        verify(catalogContext, never()).buildRecentOrderStatusContext(any());
        verify(identityApi, never()).requireActiveUser(any());
    }

    @Test
    void processText_recentSlugsAppendedToPromptAndUnknownIgnored() {
        ProductSummaryResponse tweed = product(11L, "Áo tweed greige", "ao-tweed-greige");
        ProductSummaryResponse vay = new ProductSummaryResponse(
                12L, "Váy hoa nhí", "vay-hoa-nhi", "Váy", "1201", null,
                new BigDecimal("2590000"), "https://example.com/vay.jpg", false, CatalogStatus.ACTIVE);
        when(catalogContext.buildCatalogSnapshot(any())).thenReturn(snapshot(
                Map.of("ao-tweed-greige", tweed, "vay-hoa-nhi", vay), Map.of()));
        stubLlm(new GeminiLlmClient.LlmVoiceResult("Bạn tham khảo hai món này nhé.", List.of(), null));

        service.processText("So sánh giúp mình", List.of(), "1023", null,
                List.of("ao-tweed-greige", "slug-khong-ton-tai", "vay-hoa-nhi"));

        ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
        verify(llm).chatStructured(any(), any(), any(), promptCaptor.capture());
        String prompt = promptCaptor.getValue();
        assertThat(prompt).contains("Sản phẩm khách vừa xem gần đây");
        assertThat(prompt).contains("Áo tweed greige (Áo, edition 1023)");
        assertThat(prompt).contains("Váy hoa nhí (Váy, edition 1201)");
        assertThat(prompt).contains("hết hàng");
        assertThat(prompt).doesNotContain("slug-khong-ton-tai");
    }

    @Test
    void processText_comparisonValidatedAgainstSnapshot() {
        ProductSummaryResponse tweed = product(11L, "Áo tweed greige", "ao-tweed-greige");
        ProductSummaryResponse vay = new ProductSummaryResponse(
                12L, "Váy hoa nhí", "vay-hoa-nhi", "Váy", "1201", null,
                new BigDecimal("2590000"), "https://example.com/vay.jpg", false, CatalogStatus.ACTIVE);
        when(catalogContext.buildCatalogSnapshot(any())).thenReturn(snapshot(
                Map.of("ao-tweed-greige", tweed, "vay-hoa-nhi", vay), Map.of()));
        GeminiLlmClient.ComparisonIntent comparison = new GeminiLlmClient.ComparisonIntent(
                "So sánh áo tweed và váy hoa",
                List.of(
                        new GeminiLlmClient.ComparisonItem("ao-tweed-greige", "Chất liệu sang"),
                        new GeminiLlmClient.ComparisonItem("slug-bia-999", "Bịa"),
                        new GeminiLlmClient.ComparisonItem("vay-hoa-nhi", "Nữ tính")));
        stubLlm(new GeminiLlmClient.LlmVoiceResult(
                "Mình so sánh giúp bạn nhé.", List.of("ao-tweed-greige", "vay-hoa-nhi"), null,
                null, null, comparison));

        VoiceStylistService.VoiceTurnResult result = service.processText("So sánh giúp mình", List.of(), "1023");

        VoiceComparisonCard card = result.comparison();
        assertThat(card).isNotNull();
        assertThat(card.title()).isEqualTo("So sánh áo tweed và váy hoa");
        assertThat(card.items()).extracting(VoiceComparisonCard.Item::slug)
                .containsExactly("ao-tweed-greige", "vay-hoa-nhi");
        VoiceComparisonCard.Item first = card.items().get(0);
        assertThat(first.productId()).isEqualTo(11L);
        assertThat(first.productName()).isEqualTo("Áo tweed greige");
        assertThat(first.basePrice()).isEqualByComparingTo(new BigDecimal("3490000"));
        assertThat(first.editionCode()).isEqualTo("1023");
        assertThat(first.categoryName()).isEqualTo("Áo");
        assertThat(first.inStock()).isTrue();
        assertThat(first.highlight()).isEqualTo("Chất liệu sang");
        assertThat(card.items().get(1).inStock()).isFalse();
    }

    @Test
    void processText_comparisonWithLessThanTwoValidSlugsOmitted() {
        ProductSummaryResponse tweed = product(11L, "Áo tweed greige", "ao-tweed-greige");
        when(catalogContext.buildCatalogSnapshot(any())).thenReturn(snapshot(
                Map.of("ao-tweed-greige", tweed), Map.of()));
        stubLlm(new GeminiLlmClient.LlmVoiceResult(
                "Mình gợi ý nhé.", List.of("ao-tweed-greige"), null, null, null,
                new GeminiLlmClient.ComparisonIntent("So sánh",
                        List.of(new GeminiLlmClient.ComparisonItem("ao-tweed-greige", "Đẹp"),
                                new GeminiLlmClient.ComparisonItem("slug-bia", "Bịa")))));

        VoiceStylistService.VoiceTurnResult result = service.processText("So sánh", List.of(), "1023");

        assertThat(result.comparison()).isNull();
    }

    @Test
    void processImage_usesImageFlowAndReturnsGroundedCards() {
        ProductSummaryResponse tweed = product(11L, "Áo tweed greige", "ao-tweed-greige");
        when(catalogContext.buildCatalogSnapshot(any())).thenReturn(snapshot(
                Map.of("ao-tweed-greige", tweed), Map.of()));
        when(llm.chatStructuredImage(any(), eq("image/jpeg"), eq("Hợp không?"), any(), any(), any()))
                .thenReturn(new GeminiLlmClient.LlmVoiceResult(
                        "Tông màu này hợp với Áo tweed greige ạ.", List.of("ao-tweed-greige"), null));

        VoiceStylistService.VoiceTurnResult result = service.processImage(
                new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}, "image/jpeg", "Hợp không?", "1023", null);

        assertThat(result.replyText()).contains("Áo tweed greige");
        assertThat(result.products()).extracting(c -> c.slug()).containsExactly("ao-tweed-greige");
        assertThat(result.body()).isNull();
        assertThat(result.sttProvider()).isNull();
    }
}
