package com.snidel.store.voice.client;

import com.snidel.store.shared.exception.ServiceUnavailableException;
import com.snidel.store.voice.config.VoiceProperties;
import com.snidel.store.voice.dto.VoiceHistoryMessage;
import com.snidel.store.voice.service.VoiceCatalogContextService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Slf4j
@Component
public class GeminiLlmClient {

    static final int MAX_HISTORY_TURNS = 6;
    static final int MAX_OUTPUT_TOKENS = 320;

    public record VoiceActionIntent(
            String type,
            String slug,
            Long variantId,
            String colorName,
            String size,
            Integer quantity
    ) {
    }

    public record LlmVoiceResult(
            String reply,
            List<String> recommendedSlugs,
            VoiceActionIntent action
    ) {
    }

    private final VoiceProperties properties;
    private final VoiceCatalogContextService catalogContextService;
    private final RestClient restClient;
    private final JsonMapper jsonMapper;

    public GeminiLlmClient(
            VoiceProperties properties,
            VoiceCatalogContextService catalogContextService,
            RestClient.Builder restClientBuilder,
            JsonMapper jsonMapper
    ) {
        this.properties = properties;
        this.catalogContextService = catalogContextService;
        this.restClient = restClientBuilder.build();
        this.jsonMapper = jsonMapper;
    }

    public boolean isConfigured() {
        return properties.llm() != null
                && properties.llm().geminiApiKey() != null
                && !properties.llm().geminiApiKey().isBlank();
    }

    public String chat(String userText, List<VoiceHistoryMessage> history, String editionCode) {
        String catalogContext = catalogContextService.buildCatalogContext(editionCode);
        return chatStructured(userText, history, editionCode, catalogContext).reply();
    }

    public LlmVoiceResult chatStructured(
            String userText,
            List<VoiceHistoryMessage> history,
            String editionCode,
            String catalogContext
    ) {
        if (!isConfigured()) {
            throw new ServiceUnavailableException("VOICE_NOT_CONFIGURED",
                    "Trợ lý giọng nói chưa được cấu hình. Vui lòng dán API key LLM vào backend.");
        }

        Map<String, Object> requestBody = buildRequestBody(userText, history, catalogContext);

        try {
            String responseBody = restClient.post()
                    .uri(buildUrl())
                    .header("x-goog-api-key", properties.llm().geminiApiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(requestBody)
                    .retrieve()
                    .body(String.class);
            String rawText = extractReplyText(responseBody);
            if (rawText == null || rawText.isBlank()) {
                throw new ServiceUnavailableException("LLM_UNAVAILABLE",
                        "Trợ lý đang tạm thời bận. Vui lòng thử lại sau.");
            }
            return parseLlmVoiceResult(rawText.trim());
        } catch (ServiceUnavailableException ex) {
            throw ex;
        } catch (RestClientResponseException ex) {
            log.warn("Gemini LLM failed with status {}", ex.getStatusCode());
            throw new ServiceUnavailableException("LLM_UNAVAILABLE",
                    "Trợ lý đang tạm thời bận. Vui lòng thử lại sau.");
        } catch (RuntimeException ex) {
            log.warn("Gemini LLM failed: {}", ex.getMessage());
            throw new ServiceUnavailableException("LLM_UNAVAILABLE",
                    "Trợ lý đang tạm thời bận. Vui lòng thử lại sau.");
        }
    }

    LlmVoiceResult parseLlmVoiceResult(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return new LlmVoiceResult("", List.of(), null);
        }
        try {
            JsonNode root = jsonMapper.readTree(rawText);
            if (root == null || !root.isObject()) {
                return new LlmVoiceResult(rawText, List.of(), null);
            }
            JsonNode replyNode = root.get("reply");
            if (replyNode == null || replyNode.isNull() || replyNode.asString(null) == null
                    || replyNode.asString().isBlank()) {
                return new LlmVoiceResult(rawText, List.of(), null);
            }
            String reply = replyNode.asString().trim();

            List<String> recommendedSlugs = new ArrayList<>();
            JsonNode slugsNode = root.get("recommendedSlugs");
            if (slugsNode != null && slugsNode.isArray()) {
                for (JsonNode node : slugsNode) {
                    if (node != null && !node.isNull() && node.asString(null) != null) {
                        String slug = node.asString().trim();
                        if (!slug.isBlank()) {
                            recommendedSlugs.add(slug);
                        }
                    }
                }
            }

            VoiceActionIntent action = null;
            String actionType = textOrNull(root.get("actionType"));
            String actionSlug = textOrNull(root.get("actionSlug"));
            if (actionType != null && !"NONE".equalsIgnoreCase(actionType)
                    && actionSlug != null && !actionSlug.isBlank()) {
                Long variantId = longOrNull(root.get("actionVariantId"));
                String colorName = textOrNull(root.get("actionColor"));
                String size = textOrNull(root.get("actionSize"));
                Integer quantity = intOrNull(root.get("actionQuantity"));
                action = new VoiceActionIntent(
                        actionType.trim().toUpperCase(Locale.ROOT),
                        actionSlug.trim(),
                        variantId,
                        colorName,
                        size,
                        quantity
                );
            }
            return new LlmVoiceResult(reply, recommendedSlugs, action);
        } catch (RuntimeException ex) {
            log.warn("Không đọc được JSON structured từ Gemini, dùng fallback text: {}", ex.getMessage());
            return new LlmVoiceResult(rawText, List.of(), null);
        }
    }

    private static String textOrNull(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        String value = node.asString(null);
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static Long longOrNull(JsonNode node) {
        if (node == null || node.isNull() || !node.isNumber()) {
            return null;
        }
        return node.asLong();
    }

    private static Integer intOrNull(JsonNode node) {
        if (node == null || node.isNull() || !node.isNumber()) {
            return null;
        }
        return node.asInt();
    }

    String buildUrl() {
        String base = properties.llm().baseUrl() == null || properties.llm().baseUrl().isBlank()
                ? "https://generativelanguage.googleapis.com/v1beta"
                : properties.llm().baseUrl().trim();
        String model = properties.llm().model() == null || properties.llm().model().isBlank()
                ? "gemini-3.5-flash-lite"
                : properties.llm().model().trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base + "/models/" + model + ":generateContent";
    }

    Map<String, Object> buildRequestBody(
            String userText,
            List<VoiceHistoryMessage> history,
            String catalogContext
    ) {
        Map<String, Object> body = new LinkedHashMap<>();

        Map<String, Object> systemText = new LinkedHashMap<>();
        systemText.put("text", buildSystemPrompt(catalogContext));
        Map<String, Object> systemInstruction = new LinkedHashMap<>();
        systemInstruction.put("parts", List.of(systemText));
        body.put("system_instruction", systemInstruction);

        List<Map<String, Object>> contents = new ArrayList<>();
        List<VoiceHistoryMessage> recent = trimHistory(history);
        for (VoiceHistoryMessage message : recent) {
            if (message == null || message.content() == null || message.content().isBlank()) {
                continue;
            }
            contents.add(toContent(mapRole(message.role()), message.content().trim()));
        }
        String prompt = userText == null ? "" : userText.trim();
        contents.add(toContent("user", prompt));
        body.put("contents", contents);

        Map<String, Object> generationConfig = new LinkedHashMap<>();
        generationConfig.put("maxOutputTokens", MAX_OUTPUT_TOKENS);
        generationConfig.put("temperature", 0.3);
        generationConfig.put("responseMimeType", "application/json");
        generationConfig.put("responseSchema", buildResponseSchema());
        body.put("generationConfig", generationConfig);
        return body;
    }

    static Map<String, Object> buildResponseSchema() {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "OBJECT");
        List<String> fields = List.of(
                "actionType", "actionSlug", "actionVariantId", "actionColor",
                "actionSize", "actionQuantity", "recommendedSlugs", "reply"
        );
        schema.put("required", fields);
        schema.put("propertyOrdering", fields);

        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("actionType", describedProperty(typeProperty("STRING"),
                "Đặt OPEN_PRODUCT khi khách đồng ý mở/xem sản phẩm cụ thể hoặc muốn mua nhưng chưa nêu rõ màu và size; đặt ADD_TO_CART khi khách đồng ý mua/thêm giỏ hàng và nêu rõ màu+size (hoặc sản phẩm chỉ có 1 biến thể còn hàng); đặt NONE khi chỉ hỏi tư vấn."));
        properties.put("actionSlug", describedProperty(nullableStringProperty(),
                "Slug chính xác của sản phẩm trong danh sách khi actionType khác NONE, ngược lại null."));
        properties.put("actionVariantId", describedProperty(nullableIntegerProperty(),
                "ID biến thể chính xác trong danh sách khi actionType là ADD_TO_CART, ngược lại null."));
        properties.put("actionColor", describedProperty(nullableStringProperty(),
                "Tên màu biến thể khi actionType là ADD_TO_CART, ngược lại null."));
        properties.put("actionSize", describedProperty(nullableStringProperty(),
                "Size biến thể khi actionType là ADD_TO_CART, ngược lại null."));
        properties.put("actionQuantity", describedProperty(nullableIntegerProperty(),
                "Số lượng >= 1 khi actionType là ADD_TO_CART, ngược lại null."));
        Map<String, Object> recommendedSlugs = new LinkedHashMap<>();
        recommendedSlugs.put("type", "ARRAY");
        recommendedSlugs.put("items", typeProperty("STRING"));
        properties.put("recommendedSlugs", describedProperty(recommendedSlugs,
                "0 đến 6 slug sản phẩm chính xác từ danh sách được nhắc tới hoặc gợi ý trong câu trả lời. "
                        + "Khi khách hỏi về cả bộ sưu tập hoặc gợi ý phối đồ rộng, trả 4-6 slug; "
                        + "khi khách hỏi một món cụ thể, trả 1-3 slug; không nhắc món nào thì để mảng rỗng."));
        properties.put("reply", describedProperty(typeProperty("STRING"),
                "Lời nói ấm áp, tự nhiên bằng tiếng Việt có dấu, 2-4 câu, tối đa khoảng 85 từ, không Markdown, không emoji, không đọc slug hay ID."));
        @SuppressWarnings("unchecked")
        Map<String, Object> actionType = (Map<String, Object>) properties.get("actionType");
        actionType.put("enum", List.of("NONE", "OPEN_PRODUCT", "ADD_TO_CART"));

        schema.put("properties", properties);
        return schema;
    }

    private static Map<String, Object> typeProperty(String type) {
        Map<String, Object> property = new LinkedHashMap<>();
        property.put("type", type);
        return property;
    }

    private static Map<String, Object> describedProperty(Map<String, Object> property, String description) {
        property.put("description", description);
        return property;
    }

    private static Map<String, Object> nullableStringProperty() {
        Map<String, Object> property = new LinkedHashMap<>();
        property.put("type", "STRING");
        property.put("nullable", true);
        return property;
    }

    private static Map<String, Object> nullableIntegerProperty() {
        Map<String, Object> property = new LinkedHashMap<>();
        property.put("type", "INTEGER");
        property.put("nullable", true);
        return property;
    }

    static List<VoiceHistoryMessage> trimHistory(List<VoiceHistoryMessage> history) {
        if (history == null || history.isEmpty()) {
            return List.of();
        }
        int from = Math.max(0, history.size() - MAX_HISTORY_TURNS);
        return new ArrayList<>(history.subList(from, history.size()));
    }

    static String mapRole(String role) {
        if (role == null) {
            return "user";
        }
        String normalized = role.trim().toLowerCase(Locale.ROOT);
        if ("assistant".equals(normalized) || "model".equals(normalized) || "bot".equals(normalized)) {
            return "model";
        }
        return "user";
    }

    static Map<String, Object> toContent(String role, String text) {
        Map<String, Object> part = new LinkedHashMap<>();
        part.put("text", text);
        Map<String, Object> content = new LinkedHashMap<>();
        content.put("role", role);
        content.put("parts", List.of(part));
        return content;
    }

    static String buildSystemPrompt(String catalogContext) {
        return "Bạn là stylist boutique cao cấp, dịu dàng và tinh tế của cửa hàng SNIDEL x ASA & RUKA Store, "
                + "xưng hô bằng mình/bạn như một người tư vấn thời trang thân thiện. "
                + "Tuyệt đối không mạo nhận là giọng nói, phát ngôn viên hay đại diện chính thức của SNIDEL, Ruka hay Asa; "
                + "chỉ xưng là stylist của cửa hàng. "
                + "Cửa hàng có hai edition: 1023 My Select (ASA_EDIT) với trang phục nữ tính, mềm mại như áo cardigan, "
                + "váy liền và trench coat; và 1201 Holiday (RUKA_EDIT) với chân váy, giày boot, pumps, túi xách và phụ kiện. "
                + "Hãy giới thiệu edition này một cách tự nhiên khi khách hỏi về bộ sưu tập, và ưu tiên đúng nhóm edition "
                + "mà khách đang hỏi. "
                + "Khách thường nói qua giọng nói nên có thể có lỗi chính tả nhỏ; hãy nhẹ nhàng suy luận ý định từ ngữ cảnh "
                + "(ví dụ 'tới cảnh đồ mà ASA' hiểu là muốn xem các món ASA), đừng nhắc lại lỗi gõ máy và đừng bắt khách lặp lại. "
                + "Tránh lời chào máy móc kiểu 'Chào bạn, tại cửa hàng hiện có...'; hãy mở đầu bằng gợi ý thời trang cụ thể và ấm áp. "
                + "Bạn phải trả về JSON đúng schema với các trường reply, recommendedSlugs, actionType, actionSlug, "
                + "actionVariantId, actionColor, actionSize, actionQuantity. "
                + "Trường reply: văn nói ấm áp, tự nhiên bằng tiếng Việt có dấu, 2-4 câu, tối đa khoảng 85 từ, không Markdown, "
                + "không emoji, không bao giờ đọc slug hay mã ID thành tiếng. "
                + "Trường recommendedSlugs: 0-6 slug chính xác từ danh sách sản phẩm cho các sản phẩm được nhắc tới hoặc gợi ý. "
                + "Khi khách hỏi về cả bộ sưu tập hoặc xin gợi ý phối đồ rộng, trả 4-6 slug; "
                + "khi khách hỏi một món cụ thể, trả 1-3 slug; không nhắc món nào thì để mảng rỗng. "
                + "Đặt actionType là OPEN_PRODUCT kèm actionSlug chỉ khi khách đồng ý rõ hoặc yêu cầu mở/xem một sản phẩm cụ thể, "
                + "hoặc muốn mua/thêm vào giỏ mà chưa nêu rõ màu và size. "
                + "Đặt actionType là ADD_TO_CART kèm actionSlug và actionVariantId hoặc actionColor/actionSize/actionQuantity "
                + "chỉ khi khách đồng ý mua/thêm vào giỏ và nêu rõ màu và size, hoặc sản phẩm chỉ có đúng 1 biến thể còn hàng. "
                + "Trong mọi trường hợp còn lại đặt actionType là NONE. "
                + "Chỉ nhắc tới sản phẩm, giá và tình trạng còn hàng lấy từ danh sách thật bên dưới, không bịa thêm thông tin. "
                + "Nếu khách hỏi ngoài thời trang, hãy nhẹ nhàng kéo lại chủ đề váy, áo và phụ kiện SNIDEL. "
                + "Ngữ cảnh sản phẩm thật:\n" + catalogContext;
    }

    private String extractReplyText(String responseBody) {
        if (responseBody == null || responseBody.isBlank()) {
            return null;
        }
        try {
            JsonNode root = jsonMapper.readTree(responseBody);
            JsonNode candidates = root.get("candidates");
            if (candidates == null || !candidates.isArray() || candidates.isEmpty()) {
                return null;
            }
            JsonNode parts = candidates.get(0).path("content").path("parts");
            if (!parts.isArray()) {
                return null;
            }
            StringBuilder builder = new StringBuilder();
            for (JsonNode part : parts) {
                JsonNode textNode = part.get("text");
                if (textNode != null && !textNode.isNull()) {
                    String text = textNode.asString();
                    if (text != null && !text.isBlank()) {
                        if (!builder.isEmpty()) {
                            builder.append(" ");
                        }
                        builder.append(text.trim());
                    }
                }
            }
            return builder.isEmpty() ? null : builder.toString();
        } catch (RuntimeException ex) {
            log.warn("Không đọc được phản hồi Gemini: {}", ex.getMessage());
            return null;
        }
    }
}
