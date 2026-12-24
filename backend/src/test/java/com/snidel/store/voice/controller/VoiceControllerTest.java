package com.snidel.store.voice.controller;

import com.snidel.store.catalog.api.CatalogApi;
import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.dto.response.ProductDetailResponse;
import com.snidel.store.catalog.dto.response.ProductSummaryResponse;
import com.snidel.store.catalog.dto.response.ProductVariantResponse;
import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.order.entity.Order;
import com.snidel.store.order.entity.OrderItem;
import com.snidel.store.order.repository.OrderItemRepository;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.shared.config.SecurityConfig;
import com.snidel.store.shared.exception.GlobalExceptionHandler;
import com.snidel.store.shared.exception.ServiceUnavailableException;
import com.snidel.store.voice.client.ElevenLabsTtsClient;
import com.snidel.store.voice.client.GeminiLlmClient;
import com.snidel.store.voice.client.SttFallbackOrchestrator;
import com.snidel.store.voice.config.VoiceHttpConfig;
import com.snidel.store.voice.service.VoiceCatalogContextService;
import com.snidel.store.voice.service.VoiceRateLimiter;
import com.snidel.store.voice.service.VoiceStylistService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = VoiceController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class, VoiceController.class,
        VoiceStylistService.class, VoiceCatalogContextService.class, VoiceHttpConfig.class})
@TestPropertySource(properties = {
        "app.cors.allowed-origins=http://localhost:5173",
        "app.firebase.project-id=snidel-asa-ruka-store-f5174",
        "app.firebase.jwk-set-uri=https://example.com/jwks",
        "app.voice.enabled=true",
        "app.voice.stt.deepgramApiKey=test-deepgram-key",
        "app.voice.llm.geminiApiKey=test-gemini-key",
        "app.voice.tts.elevenLabsApiKey=test-tts-key"
})
class VoiceControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JsonMapper jsonMapper;

    @MockitoBean
    private com.snidel.store.voice.config.VoiceProperties voiceProperties;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private CatalogApi catalogApi;

    @MockitoBean
    private SttFallbackOrchestrator sttOrchestrator;

    @MockitoBean
    private GeminiLlmClient llmClient;

    @MockitoBean
    private ElevenLabsTtsClient ttsClient;

    @MockitoBean
    private VoiceRateLimiter rateLimiter;

    @MockitoBean
    private OrderRepository orderRepository;

    @MockitoBean
    private OrderItemRepository orderItemRepository;

    @MockitoBean
    private IdentityApi identityApi;

    private StreamingResponseBody fakeMp3() {
        return outputStream -> outputStream.write(new byte[]{0x49, 0x44, 0x33, 0x00});
    }

    @Test
    void status_returnsConfiguredProviders() throws Exception {
        org.mockito.Mockito.when(voiceProperties.enabled()).thenReturn(true);
        org.mockito.Mockito.when(voiceProperties.sttConfigured()).thenReturn(true);
        org.mockito.Mockito.when(voiceProperties.llmConfigured()).thenReturn(true);
        org.mockito.Mockito.when(voiceProperties.ttsConfigured()).thenReturn(true);
        org.mockito.Mockito.when(voiceProperties.stt()).thenReturn(
                new com.snidel.store.voice.config.VoiceProperties.Stt("test-deepgram-key", "", ""));
        mockMvc.perform(get("/api/v1/voice/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.sttConfigured").value(true))
                .andExpect(jsonPath("$.llmConfigured").value(true))
                .andExpect(jsonPath("$.ttsConfigured").value(true))
                .andExpect(jsonPath("$.providers.sttPrimary").value("deepgram"))
                .andExpect(jsonPath("$.providers.llm").value("gemini"))
                .andExpect(jsonPath("$.providers.tts").value("elevenlabs"));
    }

    private static ProductSummaryResponse tweedProduct() {
        return new ProductSummaryResponse(
                11L, "Áo tweed greige", "ao-tweed-greige", "Áo", "1023", null,
                new BigDecimal("3490000"), "https://example.com/tweed.jpg", true, CatalogStatus.ACTIVE);
    }

    private static ProductVariantResponse tweedVariant() {
        return new ProductVariantResponse(
                101L, "SKU-TWEED-M", "Greige", "#B8B2A7", "M",
                new BigDecimal("3490000"), null, 5, CatalogStatus.ACTIVE);
    }

    private static GeminiLlmClient.LlmVoiceResult llmResult(
            String reply, List<String> slugs, GeminiLlmClient.VoiceActionIntent action) {
        return new GeminiLlmClient.LlmVoiceResult(reply, slugs, action);
    }

    private void stubCatalogWithTweed() {
        ProductSummaryResponse product = tweedProduct();
        var page = new com.snidel.store.shared.dto.PageResponse<>(
                List.of(product),
                new com.snidel.store.shared.dto.PageMeta(0, 20, 1, 1, false));
        when(catalogApi.listAdminProducts(any())).thenReturn(page);
        var detail = new ProductDetailResponse(
                11L, "Áo tweed greige", "ao-tweed-greige", null, "1023", null,
                null, null, new BigDecimal("3490000"), CatalogStatus.ACTIVE,
                List.of(tweedVariant()), List.of());
        when(catalogApi.findPublicProductBySlug(eq("ao-tweed-greige"))).thenReturn(Optional.of(detail));
        when(catalogApi.findPublicProductBySlug(any())).thenAnswer(invocation -> {
            String slug = invocation.getArgument(0);
            return "ao-tweed-greige".equals(slug) ? Optional.of(detail) : Optional.empty();
        });
    }

    @Test
    void stylist_ok_returnsAudioMpegWithEncodedHeaders() throws Exception {
        when(sttOrchestrator.transcribe(any(), eq("audio/webm")))
                .thenReturn(new SttFallbackOrchestrator.SttResult("Cho mình áo tweed màu greige", "deepgram"));
        when(llmClient.chatStructured(eq("Cho mình áo tweed màu greige"), any(), any(), any()))
                .thenReturn(llmResult("Áo tweed greige còn hàng, giá 3.490.000 VND ạ.", List.of("ao-tweed-greige"), null));
        when(ttsClient.synthesize(any())).thenReturn(fakeMp3());

        MockMultipartFile audio = new MockMultipartFile(
                "audio", "voice.webm", "audio/webm",
                "fake-audio-bytes".getBytes(StandardCharsets.UTF_8));

        var result = mockMvc.perform(multipart("/api/v1/voice/stylist")
                        .file(audio)
                        .param("editionCode", "1023"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("audio/mpeg"))
                .andExpect(header().string("X-Voice-STT-Provider", "deepgram"))
                .andReturn();

        String userHeader = result.getResponse().getHeader("X-User-Text");
        String replyHeader = result.getResponse().getHeader("X-Reply-Text");
        assertThat(userHeader).isNotNull();
        assertThat(replyHeader).isNotNull();
        assertThat(URLDecoder.decode(userHeader, StandardCharsets.UTF_8))
                .isEqualTo("Cho mình áo tweed màu greige");
        assertThat(URLDecoder.decode(replyHeader, StandardCharsets.UTF_8))
                .isEqualTo("Áo tweed greige còn hàng, giá 3.490.000 VND ạ.");
        assertThat(userHeader).doesNotContain("+");
    }

    @Test
    void stylist_emptyAudio_returns400() throws Exception {
        MockMultipartFile audio = new MockMultipartFile(
                "audio", "voice.webm", "audio/webm", new byte[0]);
        mockMvc.perform(multipart("/api/v1/voice/stylist").file(audio))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_AUDIO"));
    }

    @Test
    void stylist_rateLimited_returns429WithRetryAfter() throws Exception {
        org.mockito.Mockito.doThrow(
                        new com.snidel.store.shared.exception.TooManyRequestsException(42L))
                .when(rateLimiter).assertAllowed(any());
        MockMultipartFile audio = new MockMultipartFile(
                "audio", "voice.webm", "audio/webm",
                "fake-audio".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/v1/voice/stylist").file(audio))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "42"))
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
    }

    @Test
    void stylist_unsupportedAudioType_returns400() throws Exception {
        MockMultipartFile audio = new MockMultipartFile(
                "audio", "voice.txt", "text/plain",
                "not-audio".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/v1/voice/stylist").file(audio))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_AUDIO_TYPE"));
    }

    @Test
    void stylist_missingKeys_returns503VoiceNotConfigured() throws Exception {
        when(sttOrchestrator.transcribe(any(), any()))
                .thenThrow(new ServiceUnavailableException("VOICE_NOT_CONFIGURED",
                        "Dịch vụ nhận diện giọng nói chưa được cấu hình."));
        MockMultipartFile audio = new MockMultipartFile(
                "audio", "voice.webm", "audio/webm",
                "fake-audio".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/v1/voice/stylist").file(audio))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("VOICE_NOT_CONFIGURED"));
    }

    @Test
    void chatTts_ok_returnsAudioMpegWithEncodedHeaders() throws Exception {
        stubCatalogWithTweed();
        when(llmClient.chatStructured(eq("Áo ivory còn màu nào không?"), any(), any(), any()))
                .thenReturn(llmResult("Áo ivory còn size M ạ.", List.of(), null));
        when(ttsClient.synthesize(any())).thenReturn(fakeMp3());

        String body = "{\"text\":\"Áo ivory còn màu nào không?\",\"editionCode\":\"1023\"}";
        var result = mockMvc.perform(post("/api/v1/voice/chat-tts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("audio/mpeg"))
                .andReturn();

        String replyHeader = result.getResponse().getHeader("X-Reply-Text");
        assertThat(URLDecoder.decode(replyHeader, StandardCharsets.UTF_8))
                .isEqualTo("Áo ivory còn size M ạ.");
    }

    @Test
    void chatTts_blankText_returns400() throws Exception {
        String body = "{\"text\":\"   \"}";
        mockMvc.perform(post("/api/v1/voice/chat-tts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_TEXT"));
    }

    @Test
    void chatTts_missingLlmKey_returns503() throws Exception {
        when(llmClient.chatStructured(any(), any(), any(), any()))
                .thenThrow(new ServiceUnavailableException("VOICE_NOT_CONFIGURED",
                        "Trợ lý giọng nói chưa được cấu hình."));
        String body = "{\"text\":\"Chào bạn\"}";
        mockMvc.perform(post("/api/v1/voice/chat-tts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("VOICE_NOT_CONFIGURED"));
    }

    @Test
    void chatTts_missingLlmKey_withAudioAccept_returns503ProblemJsonNot406() throws Exception {
        when(llmClient.chatStructured(any(), any(), any(), any()))
                .thenThrow(new ServiceUnavailableException("VOICE_NOT_CONFIGURED",
                        "Trợ lý giọng nói chưa được cấu hình."));
        String body = "{\"text\":\"Chào bạn\"}";
        mockMvc.perform(post("/api/v1/voice/chat-tts")
                        .accept("audio/mpeg, application/problem+json")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("VOICE_NOT_CONFIGURED"));
    }

    @Test
    void cors_exposesVoiceHeaders() throws Exception {
        mockMvc.perform(options("/api/v1/voice/stylist")
                        .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Content-Type"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS,
                        org.hamcrest.Matchers.containsString("X-User-Text")))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS,
                        org.hamcrest.Matchers.containsString("X-Reply-Text")))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS,
                        org.hamcrest.Matchers.containsString("X-Voice-STT-Provider")))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS,
                        org.hamcrest.Matchers.containsString("X-Voice-Products")))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS,
                        org.hamcrest.Matchers.containsString("X-Voice-Outfit")))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS,
                        org.hamcrest.Matchers.containsString("X-Voice-Action")))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS,
                        org.hamcrest.Matchers.containsString("X-Voice-Comparison")))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS,
                        org.hamcrest.Matchers.containsString("Retry-After")));
    }

    @Test
    void chatTts_withAction_returnsProductsAndActionHeaders() throws Exception {
        stubCatalogWithTweed();
        var intent = new GeminiLlmClient.VoiceActionIntent(
                "ADD_TO_CART", "ao-tweed-greige", 101L, "Greige", "M", 2);
        when(llmClient.chatStructured(eq("Thêm áo tweed greige size M cho mình"), any(), any(), any()))
                .thenReturn(llmResult("Mình thêm Áo tweed greige size M vào giỏ cho bạn rồi ạ.",
                        List.of("ao-tweed-greige"), intent));
        when(ttsClient.synthesize(any())).thenReturn(fakeMp3());

        String body = "{\"text\":\"Thêm áo tweed greige size M cho mình\"}";
        var result = mockMvc.perform(post("/api/v1/voice/chat-tts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("audio/mpeg"))
                .andReturn();

        String productsHeader = result.getResponse().getHeader("X-Voice-Products");
        String actionHeader = result.getResponse().getHeader("X-Voice-Action");
        assertThat(productsHeader).isNotNull();
        assertThat(actionHeader).isNotNull();
        String productsJson = URLDecoder.decode(productsHeader, StandardCharsets.UTF_8);
        String actionJson = URLDecoder.decode(actionHeader, StandardCharsets.UTF_8);
        assertThat(productsJson).contains("\"slug\":\"ao-tweed-greige\"");
        assertThat(productsJson).contains("\"name\":\"Áo tweed greige\"");
        assertThat(actionJson).contains("\"type\":\"ADD_TO_CART\"");
        assertThat(actionJson).contains("\"variantId\":101");
        assertThat(actionJson).contains("\"sku\":\"SKU-TWEED-M\"");
        assertThat(actionJson).contains("\"quantity\":2");
        assertThat(actionJson).doesNotContain("\"colorHex\":null");
        assertThat(productsHeader).doesNotContain("+");
        assertThat(actionHeader).doesNotContain("+");
    }

    private void stubCatalogWithTweedAndVay() {
        ProductSummaryResponse tweed = tweedProduct();
        ProductSummaryResponse vay = new ProductSummaryResponse(
                12L, "Váy hoa nhí", "vay-hoa-nhi", "Váy", "1023", null,
                new BigDecimal("2590000"), "https://example.com/vay.jpg", true, CatalogStatus.ACTIVE);
        var page = new com.snidel.store.shared.dto.PageResponse<>(
                List.of(tweed, vay),
                new com.snidel.store.shared.dto.PageMeta(0, 20, 1, 2, false));
        when(catalogApi.listAdminProducts(any())).thenReturn(page);

        ProductVariantResponse vayVariant = new ProductVariantResponse(
                201L, "SKU-VAY-M", "Ivory", "#F5F0E6", "M",
                new BigDecimal("2590000"), null, 4, CatalogStatus.ACTIVE);
        var tweedDetail = new ProductDetailResponse(
                11L, "Áo tweed greige", "ao-tweed-greige", null, "1023", null,
                null, null, new BigDecimal("3490000"), CatalogStatus.ACTIVE,
                List.of(tweedVariant()), List.of());
        var vayDetail = new ProductDetailResponse(
                12L, "Váy hoa nhí", "vay-hoa-nhi", null, "1023", null,
                null, null, new BigDecimal("2590000"), CatalogStatus.ACTIVE,
                List.of(vayVariant), List.of());
        when(catalogApi.findPublicProductBySlug("ao-tweed-greige")).thenReturn(Optional.of(tweedDetail));
        when(catalogApi.findPublicProductBySlug("vay-hoa-nhi")).thenReturn(Optional.of(vayDetail));
        when(catalogApi.findPublicProductBySlug(any())).thenAnswer(invocation -> {
            String slug = invocation.getArgument(0);
            if ("ao-tweed-greige".equals(slug)) {
                return Optional.of(tweedDetail);
            }
            if ("vay-hoa-nhi".equals(slug)) {
                return Optional.of(vayDetail);
            }
            return Optional.empty();
        });
    }

    @Test
    void chatTts_withOutfit_returnsUrlEncodedOutfitHeader() throws Exception {
        stubCatalogWithTweedAndVay();
        when(llmClient.chatStructured(eq("Phối đồ giúp mình với"), any(), any(), any()))
                .thenReturn(new GeminiLlmClient.LlmVoiceResult(
                        "Mình gợi ý set áo tweed cùng váy hoa nhí cho bạn nhé.",
                        List.of("ao-tweed-greige", "vay-hoa-nhi"),
                        null,
                        "M",
                        new GeminiLlmClient.OutfitIntent(
                                "Set thanh lịch", "Tông màu hài hòa",
                                List.of("ao-tweed-greige", "vay-hoa-nhi"), "M")));
        when(ttsClient.synthesize(any())).thenReturn(fakeMp3());

        String body = "{\"text\":\"Phối đồ giúp mình với\"}";
        var result = mockMvc.perform(post("/api/v1/voice/chat-tts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();

        String outfitHeader = result.getResponse().getHeader("X-Voice-Outfit");
        assertThat(outfitHeader).isNotNull();
        assertThat(outfitHeader).doesNotContain("+");
        String outfitJson = URLDecoder.decode(outfitHeader, StandardCharsets.UTF_8);
        assertThat(outfitJson).contains("\"title\":\"Set thanh lịch\"");
        assertThat(outfitJson).contains("\"reason\":\"Tông màu hài hòa\"");
        assertThat(outfitJson).contains("\"slug\":\"ao-tweed-greige\"");
        assertThat(outfitJson).contains("\"slug\":\"vay-hoa-nhi\"");
        assertThat(outfitJson).contains("\"selectedVariantId\":101");
        assertThat(outfitJson).contains("\"variantId\":101");
        assertThat(outfitJson).contains("\"stock\":5");
    }

    @Test
    void stylist_withOutfit_returnsOutfitHeader() throws Exception {
        stubCatalogWithTweedAndVay();
        when(sttOrchestrator.transcribe(any(), eq("audio/webm")))
                .thenReturn(new SttFallbackOrchestrator.SttResult("Phối đồ giúp mình với", "deepgram"));
        when(llmClient.chatStructured(eq("Phối đồ giúp mình với"), any(), any(), any()))
                .thenReturn(new GeminiLlmClient.LlmVoiceResult(
                        "Mình gợi ý set áo tweed cùng váy hoa nhí cho bạn nhé.",
                        List.of("ao-tweed-greige", "vay-hoa-nhi"),
                        null,
                        "M",
                        new GeminiLlmClient.OutfitIntent(
                                "Set thanh lịch", "Tông màu hài hòa",
                                List.of("ao-tweed-greige", "vay-hoa-nhi"), "M")));
        when(ttsClient.synthesize(any())).thenReturn(fakeMp3());
        MockMultipartFile audio = new MockMultipartFile(
                "audio", "voice.webm", "audio/webm",
                "fake-audio-bytes".getBytes(StandardCharsets.UTF_8));

        var result = mockMvc.perform(multipart("/api/v1/voice/voice-tts").file(audio))
                .andExpect(status().isOk())
                .andReturn();

        String outfitHeader = result.getResponse().getHeader("X-Voice-Outfit");
        assertThat(outfitHeader).isNotNull();
        String outfitJson = URLDecoder.decode(outfitHeader, StandardCharsets.UTF_8);
        assertThat(outfitJson).contains("\"slug\":\"ao-tweed-greige\"");
        assertThat(outfitJson).contains("\"variantId\":201");
    }

    @Test
    void chatTts_withJwt_passesFirebaseUidAndAppendsPurchaseHistory() throws Exception {
        stubCatalogWithTweed();
        when(identityApi.requireActiveUser("uid-controller")).thenReturn(
                new AuthenticatedUser(9L, "uid-controller", "private@example.com", "Khách", "CUSTOMER", false));
        Order order = Order.builder()
                .orderCode("ORD-9")
                .userId(9L)
                .guestEmail("private@example.com")
                .guestPhone("0911222333")
                .status(OrderStatus.COMPLETED)
                .recipientName("Khách")
                .recipientPhone("0911222333")
                .shippingAddressSnapshot("Địa chỉ riêng tư")
                .build();
        order.setId(900L);
        when(orderRepository.findByUserIdOrderByCreatedAtDesc(eq(9L), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(order), PageRequest.of(0, 5), 1));
        OrderItem item = OrderItem.builder()
                .orderId(900L).productId(11L).variantId(101L)
                .productNameSnapshot("Áo tweed greige").skuSnapshot("SKU-TWEED-M")
                .colorSnapshot("Greige").sizeSnapshot("M")
                .unitPrice(new BigDecimal("3490000")).quantity(1)
                .lineTotal(new BigDecimal("3490000")).build();
        item.setId(901L);
        when(orderItemRepository.findByOrderIdIn(any())).thenReturn(List.of(item));
        when(llmClient.chatStructured(any(), any(), any(), any()))
                .thenReturn(llmResult("Bạn tham khảo set này nhé.", List.of(), null));
        when(ttsClient.synthesize(any())).thenReturn(fakeMp3());

        String body = "{\"text\":\"Gợi ý theo gu của mình\"}";
        mockMvc.perform(post("/api/v1/voice/chat-tts")
                        .with(jwt().jwt(token -> token.subject("uid-controller")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());

        verify(identityApi).requireActiveUser("uid-controller");
        ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
        verify(llmClient).chatStructured(any(), any(), any(), promptCaptor.capture());
        String prompt = promptCaptor.getValue();
        assertThat(prompt).contains("Áo tweed greige (Greige, M)");
        assertThat(prompt).doesNotContain("private@example.com");
        assertThat(prompt).doesNotContain("0911222333");
        assertThat(prompt).doesNotContain("Địa chỉ riêng tư");
    }

    @Test
    void chatTts_withComparison_returnsUrlEncodedComparisonHeader() throws Exception {
        stubCatalogWithTweedAndVay();
        when(llmClient.chatStructured(eq("So sánh hai món này giúp mình"), any(), any(), any()))
                .thenReturn(new GeminiLlmClient.LlmVoiceResult(
                        "Mình so sánh hai món này cho bạn nhé.",
                        List.of("ao-tweed-greige", "vay-hoa-nhi"),
                        null,
                        null,
                        null,
                        new GeminiLlmClient.ComparisonIntent(
                                "So sánh áo tweed và váy hoa",
                                List.of(
                                        new GeminiLlmClient.ComparisonItem("ao-tweed-greige", "Chất liệu sang"),
                                        new GeminiLlmClient.ComparisonItem("vay-hoa-nhi", "Nữ tính")))));
        when(ttsClient.synthesize(any())).thenReturn(fakeMp3());

        String body = "{\"text\":\"So sánh hai món này giúp mình\","
                + "\"recentSlugs\":[\"ao-tweed-greige\",\"vay-hoa-nhi\"]}";
        var result = mockMvc.perform(post("/api/v1/voice/chat-tts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();

        String comparisonHeader = result.getResponse().getHeader("X-Voice-Comparison");
        assertThat(comparisonHeader).isNotNull();
        assertThat(comparisonHeader).doesNotContain("+");
        String comparisonJson = URLDecoder.decode(comparisonHeader, StandardCharsets.UTF_8);
        assertThat(comparisonJson).contains("\"title\":\"So sánh áo tweed và váy hoa\"");
        assertThat(comparisonJson).contains("\"slug\":\"ao-tweed-greige\"");
        assertThat(comparisonJson).contains("\"productName\":\"Áo tweed greige\"");
        assertThat(comparisonJson).contains("\"highlight\":\"Chất liệu sang\"");
    }

    @Test
    void stylist_withRecentSlugsParam_injectsSummaryIntoPrompt() throws Exception {
        stubCatalogWithTweedAndVay();
        when(sttOrchestrator.transcribe(any(), eq("audio/webm")))
                .thenReturn(new SttFallbackOrchestrator.SttResult("So sánh giúp mình", "deepgram"));
        when(llmClient.chatStructured(eq("So sánh giúp mình"), any(), any(), any()))
                .thenReturn(llmResult("Mình so sánh giúp bạn nhé.", List.of(), null));
        when(ttsClient.synthesize(any())).thenReturn(fakeMp3());
        MockMultipartFile audio = new MockMultipartFile(
                "audio", "voice.webm", "audio/webm",
                "fake-audio-bytes".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/api/v1/voice/voice-tts")
                        .file(audio)
                        .param("recentSlugs", "[\"ao-tweed-greige\",\"vay-hoa-nhi\"]"))
                .andExpect(status().isOk());

        ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
        verify(llmClient).chatStructured(any(), any(), any(), promptCaptor.capture());
        String prompt = promptCaptor.getValue();
        assertThat(prompt).contains("Sản phẩm khách vừa xem gần đây");
        assertThat(prompt).contains("Áo tweed greige");
        assertThat(prompt).contains("Váy hoa nhí");
    }

    @Test
    void imageStylist_ok_returnsJsonWithGroundedProducts() throws Exception {
        stubCatalogWithTweed();
        when(llmClient.chatStructuredImage(any(), eq("image/jpeg"), eq("Hợp với mình không?"), any(), any(), any()))
                .thenReturn(new GeminiLlmClient.LlmVoiceResult(
                        "Tông màu này hợp với Áo tweed greige ạ.",
                        List.of("ao-tweed-greige"),
                        null));

        MockMultipartFile image = new MockMultipartFile(
                "image", "outfit.jpg", "image/jpeg",
                new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0, 0, 0, 0, 0, 0, 0});

        mockMvc.perform(multipart("/api/v1/voice/image-stylist")
                        .file(image)
                        .param("question", "Hợp với mình không?"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.replyText").value("Tông màu này hợp với Áo tweed greige ạ."))
                .andExpect(jsonPath("$.products[0].slug").value("ao-tweed-greige"));
    }

    @Test
    void imageStylist_invalidTypeOrSize_returns400() throws Exception {
        MockMultipartFile badType = new MockMultipartFile(
                "image", "outfit.gif", "image/gif",
                new byte[]{'G', 'I', 'F', '8', '9', 'a', 0, 0, 0, 0, 0, 0});
        mockMvc.perform(multipart("/api/v1/voice/image-stylist").file(badType))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_IMAGE_TYPE"));

        MockMultipartFile fakeJpeg = new MockMultipartFile(
                "image", "outfit.jpg", "image/jpeg",
                "not-an-image".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/v1/voice/image-stylist").file(fakeJpeg))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_IMAGE_TYPE"));
    }

    @Test
    void streamingBody_writesMp3Bytes() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        fakeMp3().writeTo(out);
        assertThat(out.toByteArray()).isNotEmpty();
    }
}
