package com.snidel.store.tryon.client;

import com.snidel.store.shared.exception.ServiceUnavailableException;
import com.snidel.store.voice.config.VoiceProperties;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GeminiTryOnClientTest {

    private static GeminiTryOnClient clientWithKey(String apiKey) {
        VoiceProperties properties = new VoiceProperties(
                true,
                new VoiceProperties.Stt("dg", "", "", ""),
                new VoiceProperties.Llm(apiKey, "gemini-3.5-flash-lite", "https://example.com/v1/"),
                new VoiceProperties.Tts("tts-key")
        );
        return new GeminiTryOnClient(
                properties,
                RestClient.builder(),
                JsonMapper.builder().build(),
                "gemini-2.5-flash-image"
        );
    }

    @Test
    void missingKey_isNotConfiguredAndGenerateThrows503() {
        GeminiTryOnClient client = clientWithKey("");
        assertThat(client.isConfigured()).isFalse();
        assertThatThrownBy(() -> client.generate(new byte[]{1, 2, 3}, "image/jpeg", "Váy", "Mô tả", "1023"))
                .isInstanceOf(ServiceUnavailableException.class)
                .extracting(ex -> ((ServiceUnavailableException) ex).getCode())
                .isEqualTo("TRYON_NOT_CONFIGURED");
    }

    @Test
    void buildUrl_usesImageModelAndTrimsTrailingSlash() {
        GeminiTryOnClient client = clientWithKey("test-key");
        assertThat(client.isConfigured()).isTrue();
        assertThat(client.buildUrl()).isEqualTo("https://example.com/v1/models/gemini-2.5-flash-image:generateContent");
    }

    @Test
    void buildRequestBody_includesInlineImagePromptAndModalities() {
        GeminiTryOnClient client = clientWithKey("test-key");
        byte[] imageBytes = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x01, 0x02};
        Map<String, Object> body = client.buildRequestBody(
                imageBytes, "image/jpeg", "Váy hoa nhí", "Váy liền dáng midi", "1023");

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> contents = (List<Map<String, Object>>) body.get("contents");
        assertThat(contents).hasSize(1);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> parts = (List<Map<String, Object>>) contents.get(0).get("parts");
        assertThat(parts).hasSize(2);
        @SuppressWarnings("unchecked")
        Map<String, Object> inlineData = (Map<String, Object>) parts.get(0).get("inline_data");
        assertThat(inlineData.get("mime_type")).isEqualTo("image/jpeg");
        assertThat(inlineData.get("data")).isEqualTo("/9j/AQI=");
        assertThat((String) parts.get(1).get("text"))
                .contains("Váy hoa nhí")
                .contains("Váy liền dáng midi")
                .contains("1023");

        @SuppressWarnings("unchecked")
        Map<String, Object> generationConfig = (Map<String, Object>) body.get("generationConfig");
        assertThat(generationConfig.get("responseModalities")).isEqualTo(List.of("TEXT", "IMAGE"));
    }

    @Test
    void parseResponse_extractsDataUrlAndCaption() {
        GeminiTryOnClient client = clientWithKey("test-key");
        String json = "{\"candidates\":[{\"content\":{\"parts\":["
                + "{\"inlineData\":{\"mimeType\":\"image/png\",\"data\":\"AAAA\"}},"
                + "{\"text\":\"Phối cùng blazer mỏng.\"}]}}]}";
        GeminiTryOnClient.TryOnImageResult result = client.parseResponse(json);
        assertThat(result.resultImageDataUrl()).isEqualTo("data:image/png;base64,AAAA");
        assertThat(result.stylingCaption()).isEqualTo("Phối cùng blazer mỏng.");
    }

    @Test
    void parseResponse_withoutImage_throwsGenerationFailed() {
        GeminiTryOnClient client = clientWithKey("test-key");
        String json = "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Chỉ có chữ\"}]}}]}";
        assertThatThrownBy(() -> client.parseResponse(json))
                .isInstanceOf(ServiceUnavailableException.class)
                .extracting(ex -> ((ServiceUnavailableException) ex).getCode())
                .isEqualTo("TRYON_GENERATION_FAILED");
    }
}
