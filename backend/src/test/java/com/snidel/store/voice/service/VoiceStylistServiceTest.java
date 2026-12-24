package com.snidel.store.voice.service;

import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.dto.response.ProductSummaryResponse;
import com.snidel.store.catalog.dto.response.ProductVariantResponse;
import com.snidel.store.voice.client.ElevenLabsTtsClient;
import com.snidel.store.voice.client.GeminiLlmClient;
import com.snidel.store.voice.client.SttFallbackOrchestrator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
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
        service = new VoiceStylistService(stt, llm, tts, catalogContext);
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
}
