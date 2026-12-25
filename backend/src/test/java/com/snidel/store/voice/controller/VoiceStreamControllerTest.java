package com.snidel.store.voice.controller;

import com.snidel.store.catalog.api.CatalogApi;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.order.repository.OrderItemRepository;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.shared.config.SecurityConfig;
import com.snidel.store.shared.exception.GlobalExceptionHandler;
import com.snidel.store.shared.exception.ServiceUnavailableException;
import com.snidel.store.voice.client.ElevenLabsTtsClient;
import com.snidel.store.voice.client.GeminiLlmClient;
import com.snidel.store.voice.client.SttFallbackOrchestrator;
import com.snidel.store.voice.config.VoiceHttpConfig;
import com.snidel.store.voice.config.VoiceProperties;
import com.snidel.store.voice.service.VoiceCatalogContextService;
import com.snidel.store.voice.service.VoiceRateLimiter;
import com.snidel.store.voice.service.VoiceStylistService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = VoiceController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class, VoiceController.class,
        VoiceStylistService.class, VoiceCatalogContextService.class, VoiceHttpConfig.class})
@TestPropertySource(properties = {
        "app.cors.allowed-origins=http://localhost:5173",
        "app.firebase.project-id=snidel-asa-ruka-store-f5174",
        "app.firebase.jwk-set-uri=https://example.com/jwks",
        "app.voice.enabled=true",
        "app.voice.llm.geminiApiKey=test-gemini-key",
        "app.voice.tts.elevenLabsApiKey=test-tts-key"
})
class VoiceStreamControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private VoiceProperties voiceProperties;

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

    private void stubStream(String... deltas) {
        doAnswer(invocation -> {
            Consumer<String> onDelta = invocation.getArgument(3);
            for (String delta : deltas) {
                onDelta.accept(delta);
            }
            return null;
        }).when(llmClient).streamPlainTextReply(any(), any(), any(), any());
    }

    private void stubTtsOk() {
        when(ttsClient.isConfigured()).thenReturn(true);
        when(ttsClient.synthesize(any())).thenAnswer(invocation ->
                (StreamingResponseBody) out -> out.write(new byte[]{0x49, 0x44, 0x33, 0x01}));
    }

    private String runStream(String query, String body) throws Exception {
        MvcResult started = mockMvc.perform(post("/api/v1/voice/chat-stream")
                        .with(jwt())
                        .queryParam("includeAudio", query)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(request().asyncStarted())
                .andReturn();
        MvcResult completed = mockMvc.perform(asyncDispatch(started))
                .andExpect(status().isOk())
                .andReturn();
        return completed.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    @Test
    void chatStream_emitsTranscriptSentenceAudioAndDone() throws Exception {
        stubStream("Chiếc áo tweed này rất hợp với bạn. ",
                "Bạn thử size M nhé!");
        stubTtsOk();

        String sse = runStream("true",
                "{\"text\":\"Tư vấn áo tweed\"}");

        assertThat(sse).contains("event:transcript");
        assertThat(sse).contains("\"text\":\"Tư vấn áo tweed\"");
        assertThat(sse).contains("event:sentence");
        assertThat(sse).contains("\"index\":0");
        assertThat(sse).contains("Chiếc áo tweed này rất hợp với bạn.");
        assertThat(sse).contains("\"index\":1");
        assertThat(sse).contains("Bạn thử size M nhé!");
        assertThat(sse).contains("event:audio");
        assertThat(sse).contains("\"mimeType\":\"audio/mpeg\"");
        assertThat(sse).contains("\"base64\":\"SUQzAQ==\"");
        assertThat(sse).contains("event:done");
        assertThat(sse).contains("\"sentenceCount\":2");
        assertThat(sse).contains("\"fullText\":\"Chiếc áo tweed này rất hợp với bạn. Bạn thử size M nhé!\"");
        assertThat(sse).contains("\"firstChunkMs\"");
        assertThat(sse).doesNotContain("event:error");
    }

    @Test
    void chatStream_withoutAudio_skipsAudioEvents() throws Exception {
        stubStream("Chiếc cardigan len màu kem này rất dễ phối. ");

        String sse = runStream("false",
                "{\"text\":\"Gợi ý set đồ\"}");

        assertThat(sse).contains("event:sentence");
        assertThat(sse).doesNotContain("event:audio");
        assertThat(sse).contains("event:done");
    }

    @Test
    void chatStream_ttsFailureStillStreamsTextAndDone() throws Exception {
        stubStream("Áo tweed còn size M màu greige nhé. ",
                "Bạn xem thêm chân váy dài nha.");
        when(ttsClient.isConfigured()).thenReturn(true);
        when(ttsClient.synthesize(any()))
                .thenThrow(new ServiceUnavailableException("TTS_UNAVAILABLE", "TTS tạm bận"));

        String sse = runStream("true",
                "{\"text\":\"Tư vấn áo tweed\"}");

        assertThat(sse).contains("event:sentence");
        assertThat(sse).contains("Áo tweed còn size M màu greige nhé.");
        assertThat(sse).contains("Bạn xem thêm chân váy dài nha.");
        assertThat(sse).doesNotContain("event:audio");
        assertThat(sse).contains("event:done");
        assertThat(sse).contains("\"sentenceCount\":2");
        assertThat(sse).doesNotContain("event:error");
    }

    @Test
    void chatStream_llmFailureEmitsErrorEvent() throws Exception {
        doAnswer(invocation -> {
            throw new ServiceUnavailableException("LLM_UNAVAILABLE", "Trợ lý tạm bận");
        }).when(llmClient).streamPlainTextReply(any(), any(), any(), any());

        String sse = runStream("false",
                "{\"text\":\"Tư vấn áo tweed\"}");

        assertThat(sse).contains("event:transcript");
        assertThat(sse).contains("event:error");
        assertThat(sse).contains("\"code\":\"LLM_UNAVAILABLE\"");
        assertThat(sse).doesNotContain("event:done");
    }

    @Test
    void chatStream_blankTextReturns400() throws Exception {
        mockMvc.perform(post("/api/v1/voice/chat-stream")
                        .with(jwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"   \"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void chatStream_respectsRateLimiter() throws Exception {
        org.mockito.Mockito.doThrow(
                        new com.snidel.store.shared.exception.TooManyRequestsException(5L))
                .when(rateLimiter).assertAllowed(any());

        mockMvc.perform(post("/api/v1/voice/chat-stream")
                        .with(jwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"Tư vấn áo\"}"))
                .andExpect(status().isTooManyRequests());
    }
}
