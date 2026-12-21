package com.snidel.store.voice.controller;

import com.snidel.store.catalog.api.CatalogApi;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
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
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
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

    @Test
    void stylist_ok_returnsAudioMpegWithEncodedHeaders() throws Exception {
        when(sttOrchestrator.transcribe(any(), eq("audio/webm")))
                .thenReturn(new SttFallbackOrchestrator.SttResult("Cho mình áo tweed màu greige", "deepgram"));
        when(llmClient.chat(eq("Cho mình áo tweed màu greige"), any(), any()))
                .thenReturn("Áo tweed greige còn hàng, giá 3.490.000 VND ạ.");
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
        when(llmClient.chat(eq("Áo ivory còn màu nào không?"), any(), any()))
                .thenReturn("Áo ivory còn size M ạ.");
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
        when(llmClient.chat(any(), any(), any()))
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
        when(llmClient.chat(any(), any(), any()))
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
                        org.hamcrest.Matchers.containsString("Retry-After")));
    }

    @Test
    void streamingBody_writesMp3Bytes() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        fakeMp3().writeTo(out);
        assertThat(out.toByteArray()).isNotEmpty();
    }
}
