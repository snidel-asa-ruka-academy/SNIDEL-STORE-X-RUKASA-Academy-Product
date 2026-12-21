package com.snidel.store.voice.client;

import com.snidel.store.voice.config.VoiceProperties;
import com.snidel.store.voice.service.VoiceCatalogContextService;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class GeminiLlmClientTest {

    private GeminiLlmClient client() {
        VoiceProperties properties = new VoiceProperties(
                true,
                new VoiceProperties.Stt("dg", "", "", ""),
                new VoiceProperties.Llm("test-key", "gemini-2.5-flash-lite", "https://example.com/v1"),
                new VoiceProperties.Tts("tts-key")
        );
        VoiceCatalogContextService catalogContext = mock(VoiceCatalogContextService.class);
        RestClient.Builder builder = RestClient.builder();
        return new GeminiLlmClient(properties, catalogContext, builder, JsonMapper.builder().build());
    }

    @Test
    void parseStructuredJson_extractsReplySlugsAndAction() {
        GeminiLlmClient client = client();
        String json = "{\"reply\":\"Mình thêm áo rồi ạ.\",\"recommendedSlugs\":[\"ao-tweed\",\"ao-khac\"],"
                + "\"actionType\":\"ADD_TO_CART\",\"actionSlug\":\"ao-tweed\",\"actionVariantId\":101,"
                + "\"actionColor\":\"Greige\",\"actionSize\":\"M\",\"actionQuantity\":2}";
        GeminiLlmClient.LlmVoiceResult result = client.parseLlmVoiceResult(json);
        assertThat(result.reply()).isEqualTo("Mình thêm áo rồi ạ.");
        assertThat(result.recommendedSlugs()).containsExactly("ao-tweed", "ao-khac");
        assertThat(result.action()).isNotNull();
        assertThat(result.action().type()).isEqualTo("ADD_TO_CART");
        assertThat(result.action().slug()).isEqualTo("ao-tweed");
        assertThat(result.action().variantId()).isEqualTo(101L);
        assertThat(result.action().colorName()).isEqualTo("Greige");
        assertThat(result.action().size()).isEqualTo("M");
        assertThat(result.action().quantity()).isEqualTo(2);
    }

    @Test
    void parseStructuredJson_noneActionBecomesNull() {
        GeminiLlmClient client = client();
        String json = "{\"reply\":\"Chào bạn.\",\"recommendedSlugs\":[],\"actionType\":\"NONE\"}";
        GeminiLlmClient.LlmVoiceResult result = client.parseLlmVoiceResult(json);
        assertThat(result.reply()).isEqualTo("Chào bạn.");
        assertThat(result.recommendedSlugs()).isEmpty();
        assertThat(result.action()).isNull();
    }

    @Test
    void parsePlainText_fallsBackToRawReply() {
        GeminiLlmClient client = client();
        GeminiLlmClient.LlmVoiceResult result = client.parseLlmVoiceResult("Đây là câu trả lời thường, không phải JSON.");
        assertThat(result.reply()).isEqualTo("Đây là câu trả lời thường, không phải JSON.");
        assertThat(result.recommendedSlugs()).isEmpty();
        assertThat(result.action()).isNull();
    }

    @Test
    void parseJsonWithoutReply_fallsBackToRawText() {
        GeminiLlmClient client = client();
        String raw = "{\"recommendedSlugs\":[\"ao-tweed\"]}";
        GeminiLlmClient.LlmVoiceResult result = client.parseLlmVoiceResult(raw);
        assertThat(result.reply()).isEqualTo(raw);
        assertThat(result.recommendedSlugs()).isEmpty();
        assertThat(result.action()).isNull();
    }

    @Test
    void buildRequestBody_usesJsonSchemaAnd320Tokens() {
        GeminiLlmClient client = client();
        Map<String, Object> body = client.buildRequestBody("Xin chào", List.of(), "catalog");
        @SuppressWarnings("unchecked")
        Map<String, Object> generationConfig = (Map<String, Object>) body.get("generationConfig");
        assertThat(generationConfig.get("maxOutputTokens")).isEqualTo(320);
        assertThat(generationConfig.get("responseMimeType")).isEqualTo("application/json");
        @SuppressWarnings("unchecked")
        Map<String, Object> schema = (Map<String, Object>) generationConfig.get("responseSchema");
        assertThat(schema.get("type")).isEqualTo("OBJECT");
        @SuppressWarnings("unchecked")
        Map<String, Object> properties = (Map<String, Object>) schema.get("properties");
        List<String> fields = List.of(
                "actionType", "actionSlug", "actionVariantId", "actionColor",
                "actionSize", "actionQuantity", "recommendedSlugs", "reply");
        assertThat(schema.get("required")).isEqualTo(fields);
        assertThat(schema.get("propertyOrdering")).isEqualTo(fields);
        assertThat(((List<?>) schema.get("propertyOrdering")).indexOf("actionType"))
                .isLessThan(((List<?>) schema.get("propertyOrdering")).indexOf("reply"));
        assertThat(properties.keySet()).contains(
                "reply", "recommendedSlugs", "actionType", "actionSlug",
                "actionVariantId", "actionColor", "actionSize", "actionQuantity");
        properties.values().forEach(property -> {
            @SuppressWarnings("unchecked")
            Map<String, Object> propertySchema = (Map<String, Object>) property;
            assertThat(propertySchema.get("description")).isInstanceOf(String.class);
            assertThat((String) propertySchema.get("description")).isNotBlank();
        });
        @SuppressWarnings("unchecked")
        Map<String, Object> actionType = (Map<String, Object>) properties.get("actionType");
        assertThat(actionType.get("enum")).isEqualTo(List.of("NONE", "OPEN_PRODUCT", "ADD_TO_CART"));
    }

    @Test
    void buildSystemPrompt_instructsCardsAndActions() {
        String prompt = GeminiLlmClient.buildSystemPrompt("catalog line");
        assertThat(prompt).contains("độc lập");
        assertThat(prompt).contains("recommendedSlugs");
        assertThat(prompt).contains("OPEN_PRODUCT");
        assertThat(prompt).contains("ADD_TO_CART");
        assertThat(prompt).contains("NONE");
        assertThat(prompt).contains("không bao giờ đọc slug");
    }
}
