package com.snidel.store.voice.client;

import com.snidel.store.voice.config.VoiceProperties;
import com.snidel.store.voice.service.VoiceCatalogContextService;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class GeminiLlmClientTest {

    private GeminiLlmClient client() {
        return clientWithKey("test-key");
    }

    private GeminiLlmClient clientWithKey(String apiKey) {
        VoiceProperties properties = new VoiceProperties(
                true,
                new VoiceProperties.Stt("dg", "", "", ""),
                new VoiceProperties.Llm(apiKey, "gemini-3.5-flash-lite", "https://example.com/v1"),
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
                "actionSize", "actionQuantity", "actionEditionCode", "actionCategorySlug",
                "actionMaxPrice", "actionSort", "actionSearchQuery",
                "recommendedSlugs", "recommendedSize", "outfitSlugs", "outfitTitle",
                "outfitReason", "comparison", "reply");
        assertThat(schema.get("required")).isEqualTo(fields);
        assertThat(schema.get("propertyOrdering")).isEqualTo(fields);
        assertThat(((List<?>) schema.get("propertyOrdering")).indexOf("actionType"))
                .isLessThan(((List<?>) schema.get("propertyOrdering")).indexOf("reply"));
        assertThat(properties.keySet()).contains(
                "reply", "recommendedSlugs", "recommendedSize", "actionType", "actionSlug",
                "actionVariantId", "actionColor", "actionSize", "actionQuantity",
                "actionEditionCode", "actionCategorySlug", "actionMaxPrice", "actionSort",
                "actionSearchQuery", "outfitSlugs", "outfitTitle", "outfitReason", "comparison");
        properties.values().forEach(property -> {
            @SuppressWarnings("unchecked")
            Map<String, Object> propertySchema = (Map<String, Object>) property;
            assertThat(propertySchema.get("description")).isInstanceOf(String.class);
            assertThat((String) propertySchema.get("description")).isNotBlank();
        });
        @SuppressWarnings("unchecked")
        Map<String, Object> actionType = (Map<String, Object>) properties.get("actionType");
        assertThat(actionType.get("enum")).isEqualTo(List.of("NONE", "OPEN_PRODUCT", "ADD_TO_CART", "FILTER_CATALOG"));
    }

    @Test
    void parseStructuredJson_filterCatalogActionAndOutfit() {
        GeminiLlmClient client = client();
        String json = "{\"reply\":\"Set đồ này hợp với bạn ạ.\","
                + "\"recommendedSlugs\":[\"ao-tweed\",\"vay-hoa\"],"
                + "\"recommendedSize\":\"M\","
                + "\"outfitSlugs\":[\"ao-tweed\",\"vay-hoa\"],"
                + "\"outfitTitle\":\"Set thanh lịch\","
                + "\"outfitReason\":\"Tông màu hài hòa\","
                + "\"actionType\":\"FILTER_CATALOG\","
                + "\"actionSlug\":null,"
                + "\"actionEditionCode\":\"1023\","
                + "\"actionCategorySlug\":\"vay\","
                + "\"actionMaxPrice\":1500000,"
                + "\"actionSize\":\"M\","
                + "\"actionSort\":\"basePrice,asc\","
                + "\"actionSearchQuery\":\"midi\"}";
        GeminiLlmClient.LlmVoiceResult result = client.parseLlmVoiceResult(json);
        assertThat(result.recommendedSize()).isEqualTo("M");
        assertThat(result.outfit()).isNotNull();
        assertThat(result.outfit().title()).isEqualTo("Set thanh lịch");
        assertThat(result.outfit().reason()).isEqualTo("Tông màu hài hòa");
        assertThat(result.outfit().slugs()).containsExactly("ao-tweed", "vay-hoa");
        assertThat(result.outfit().recommendedSize()).isEqualTo("M");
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
    void parseStructuredJson_nestedOutfitObjectSupported() {
        GeminiLlmClient client = client();
        String json = "{\"reply\":\"Mình gợi ý set này nhé.\",\"outfit\":{"
                + "\"slugs\":[\"ao-tweed\",\"vay-hoa\"],\"title\":\"Set dịu dàng\","
                + "\"reason\":\"Hợp dáng\",\"recommendedSize\":\"S\"}}";
        GeminiLlmClient.LlmVoiceResult result = client.parseLlmVoiceResult(json);
        assertThat(result.outfit()).isNotNull();
        assertThat(result.outfit().slugs()).containsExactly("ao-tweed", "vay-hoa");
        assertThat(result.outfit().title()).isEqualTo("Set dịu dàng");
        assertThat(result.outfit().recommendedSize()).isEqualTo("S");
        assertThat(result.recommendedSize()).isEqualTo("S");
    }

    @Test
    void buildSystemPrompt_instructsCardsAndActions() {
        String prompt = GeminiLlmClient.buildSystemPrompt("catalog line");
        assertThat(prompt).contains("stylist boutique");
        assertThat(prompt).contains("không mạo nhận");
        assertThat(prompt).contains("1023 My Select");
        assertThat(prompt).contains("ASA_EDIT");
        assertThat(prompt).contains("1201 Holiday");
        assertThat(prompt).contains("RUKA_EDIT");
        assertThat(prompt).contains("tới cảnh đồ mà ASA");
        assertThat(prompt).contains("recommendedSlugs");
        assertThat(prompt).contains("0-6");
        assertThat(prompt).contains("OPEN_PRODUCT");
        assertThat(prompt).contains("ADD_TO_CART");
        assertThat(prompt).contains("FILTER_CATALOG");
        assertThat(prompt).contains("XS, S, M hoặc L");
        assertThat(prompt).containsPattern("1m50|1m58");
        assertThat(prompt).contains("recommendedSize");
        assertThat(prompt).contains("2-4 slug");
        assertThat(prompt).contains("outfitSlugs");
        assertThat(prompt).contains("actionMaxPrice");
        assertThat(prompt).contains("thông tin cá nhân");
        assertThat(prompt).contains("NONE");
        assertThat(prompt).contains("không bao giờ đọc slug");
        assertThat(prompt).contains("Restock Alert");
        assertThat(prompt).contains("/my-select");
        assertThat(prompt).contains("/lookup");
        assertThat(prompt).contains("voucher tốt nhất");
        assertThat(prompt).contains("SNIDEL200");
    }

    @Test
    void buildSystemPrompt_instructsSafeOrderStatusAndNoGuestFabrication() {
        String prompt = GeminiLlmClient.buildSystemPrompt("catalog line");
        assertThat(prompt).contains("trạng thái đơn hàng gần nhất");
        assertThat(prompt).contains("mã đơn");
        assertThat(prompt).contains("PENDING hoặc CONFIRMED");
        assertThat(prompt).contains("/account");
        assertThat(prompt).contains("không bịa đơn hàng");
        assertThat(prompt).contains("/lookup");
    }

    @Test
    void buildResponseSchema_allowsUpToSixRecommendedSlugs() {
        @SuppressWarnings("unchecked")
        Map<String, Object> schema = GeminiLlmClient.buildResponseSchema();
        @SuppressWarnings("unchecked")
        Map<String, Object> properties = (Map<String, Object>) schema.get("properties");
        @SuppressWarnings("unchecked")
        Map<String, Object> recommended = (Map<String, Object>) properties.get("recommendedSlugs");
        assertThat((String) recommended.get("description")).contains("0 đến 6");
        @SuppressWarnings("unchecked")
        Map<String, Object> reply = (Map<String, Object>) properties.get("reply");
        assertThat((String) reply.get("description")).contains("85 từ");
        @SuppressWarnings("unchecked")
        Map<String, Object> outfitSlugs = (Map<String, Object>) properties.get("outfitSlugs");
        assertThat((String) outfitSlugs.get("description")).contains("2 đến 4");
        @SuppressWarnings("unchecked")
        Map<String, Object> recommendedSize = (Map<String, Object>) properties.get("recommendedSize");
        assertThat((String) recommendedSize.get("description")).contains("XS");
        @SuppressWarnings("unchecked")
        Map<String, Object> comparison = (Map<String, Object>) properties.get("comparison");
        assertThat(comparison.get("nullable")).isEqualTo(true);
        @SuppressWarnings("unchecked")
        Map<String, Object> comparisonProperties = (Map<String, Object>) comparison.get("properties");
        assertThat(comparisonProperties).containsKeys("title", "items");
        @SuppressWarnings("unchecked")
        Map<String, Object> comparisonItems = (Map<String, Object>) comparisonProperties.get("items");
        assertThat(comparisonItems.get("type")).isEqualTo("ARRAY");
    }

    @Test
    void parseStructuredJson_comparisonParsed() {
        GeminiLlmClient client = client();
        String json = "{\"reply\":\"Mình so sánh hai món này nhé.\","
                + "\"comparison\":{\"title\":\"Áo tweed hay váy hoa\",\"items\":["
                + "{\"slug\":\"ao-tweed\",\"highlight\":\"Chất liệu sang, dễ mặc\"},"
                + "{\"slug\":\"vay-hoa\",\"highlight\":\"Nữ tính, nổi bật\"}]}}";
        GeminiLlmClient.LlmVoiceResult result = client.parseLlmVoiceResult(json);
        assertThat(result.comparison()).isNotNull();
        assertThat(result.comparison().title()).isEqualTo("Áo tweed hay váy hoa");
        assertThat(result.comparison().items()).extracting(GeminiLlmClient.ComparisonItem::slug)
                .containsExactly("ao-tweed", "vay-hoa");
        assertThat(result.comparison().items()).extracting(GeminiLlmClient.ComparisonItem::highlight)
                .containsExactly("Chất liệu sang, dễ mặc", "Nữ tính, nổi bật");
    }

    @Test
    void parseStructuredJson_comparisonWithNoValidItemsBecomesNull() {
        GeminiLlmClient client = client();
        String json = "{\"reply\":\"Mình gợi ý thêm nhé.\",\"comparison\":{\"title\":\"So sánh\",\"items\":[]}}";
        GeminiLlmClient.LlmVoiceResult result = client.parseLlmVoiceResult(json);
        assertThat(result.comparison()).isNull();
    }

    @Test
    void buildImageRequestBody_usesInlineDataAndPrompt() {
        GeminiLlmClient client = client();
        byte[] imageBytes = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x01, 0x02};
        Map<String, Object> body = client.buildImageRequestBody(
                imageBytes, "image/jpeg", "Gợi ý đồ hợp với ảnh", List.of(), "catalog");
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
        assertThat(parts.get(1).get("text")).isEqualTo("Gợi ý đồ hợp với ảnh");
    }

    @Test
    void parseProductCopyResult_extractsAllStructuredFields() {
        GeminiLlmClient client = client();
        String json = "{\"description\":\"Váy liền hoa nhí dáng midi.\","
                + "\"stylingNote\":\"Phối cùng blazer mỏng.\","
                + "\"altText\":\"Váy hoa nhí màu kem.\","
                + "\"detectedMaterial\":\"Len / Dệt kim\"}";
        GeminiLlmClient.ProductCopyResult result = client.parseProductCopyResult(json);
        assertThat(result.description()).isEqualTo("Váy liền hoa nhí dáng midi.");
        assertThat(result.stylingNote()).isEqualTo("Phối cùng blazer mỏng.");
        assertThat(result.altText()).isEqualTo("Váy hoa nhí màu kem.");
        assertThat(result.detectedMaterial()).isEqualTo("Len / Dệt kim");
    }

    @Test
    void parseProductCopyResult_plainTextFallsBackToDescription() {
        GeminiLlmClient client = client();
        GeminiLlmClient.ProductCopyResult result = client.parseProductCopyResult("Mô tả thường");
        assertThat(result.description()).isEqualTo("Mô tả thường");
        assertThat(result.stylingNote()).isEmpty();
        assertThat(result.altText()).isEmpty();
        assertThat(result.detectedMaterial()).isEmpty();
    }

    @Test
    void buildProductCopyRequestBody_usesInlineDataAndCopySchema() {
        GeminiLlmClient client = client();
        byte[] imageBytes = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x01, 0x02};
        Map<String, Object> body = client.buildProductCopyRequestBody(
                imageBytes, "image/jpeg", "Váy hoa nhí", "1023");

        @SuppressWarnings("unchecked")
        Map<String, Object> systemInstruction = (Map<String, Object>) body.get("system_instruction");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> systemParts = (List<Map<String, Object>>) systemInstruction.get("parts");
        assertThat((String) systemParts.get(0).get("text")).contains("Street × Formal");
        assertThat((String) systemParts.get(0).get("text")).contains("detectedMaterial");

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> contents = (List<Map<String, Object>>) body.get("contents");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> parts = (List<Map<String, Object>>) contents.get(0).get("parts");
        @SuppressWarnings("unchecked")
        Map<String, Object> inlineData = (Map<String, Object>) parts.get(0).get("inline_data");
        assertThat(inlineData.get("mime_type")).isEqualTo("image/jpeg");
        assertThat(inlineData.get("data")).isEqualTo("/9j/AQI=");
        assertThat((String) parts.get(1).get("text")).contains("Váy hoa nhí").contains("1023");

        @SuppressWarnings("unchecked")
        Map<String, Object> generationConfig = (Map<String, Object>) body.get("generationConfig");
        assertThat(generationConfig.get("maxOutputTokens")).isEqualTo(600);
        assertThat(generationConfig.get("responseMimeType")).isEqualTo("application/json");
        @SuppressWarnings("unchecked")
        Map<String, Object> schema = (Map<String, Object>) generationConfig.get("responseSchema");
        assertThat(schema.get("required"))
                .isEqualTo(List.of("description", "stylingNote", "altText", "detectedMaterial"));
        @SuppressWarnings("unchecked")
        Map<String, Object> properties = (Map<String, Object>) schema.get("properties");
        assertThat(properties).containsKeys("description", "stylingNote", "altText", "detectedMaterial");
    }

    @Test
    void generateProductCopyFromImage_missingKey_throws503AiCopyNotConfigured() {
        GeminiLlmClient client = clientWithKey("");
        assertThat(client.isConfigured()).isFalse();
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                        client.generateProductCopyFromImage(new byte[]{1, 2, 3}, "image/jpeg", null, null))
                .isInstanceOf(com.snidel.store.shared.exception.ServiceUnavailableException.class)
                .extracting(ex -> ((com.snidel.store.shared.exception.ServiceUnavailableException) ex).getCode())
                .isEqualTo("AI_COPY_NOT_CONFIGURED");
    }
}
