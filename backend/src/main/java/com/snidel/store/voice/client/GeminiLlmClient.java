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

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Stream;

@Slf4j
@Component
public class GeminiLlmClient {

    static final int MAX_HISTORY_TURNS = 6;
    static final int MAX_OUTPUT_TOKENS = 320;
    static final int MAX_COPY_OUTPUT_TOKENS = 600;
    static final int MAX_STREAM_OUTPUT_TOKENS = 280;
    static final int MAX_REVIEW_SUMMARY_OUTPUT_TOKENS = 600;
    static final int MAX_PROS_SUMMARY_LENGTH = 400;
    static final int MAX_CAUTION_SUMMARY_LENGTH = 400;
    static final int MAX_FIT_VERDICT_LENGTH = 250;
    static final int MAX_MODEL_NAME_LENGTH = 64;

    public record ProductCopyResult(
            String description,
            String stylingNote,
            String altText,
            String detectedMaterial
    ) {
    }

    public record ReviewSummaryResult(
            String prosSummary,
            String cautionSummary,
            String fitVerdict,
            String modelName
    ) {
    }

    public record VoiceActionIntent(
            String type,
            String slug,
            Long variantId,
            String colorName,
            String size,
            Integer quantity,
            String editionCode,
            String categorySlug,
            BigDecimal maxPrice,
            String sort,
            String searchQuery
    ) {
        public VoiceActionIntent(
                String type,
                String slug,
                Long variantId,
                String colorName,
                String size,
                Integer quantity
        ) {
            this(type, slug, variantId, colorName, size, quantity, null, null, null, null, null);
        }
    }

    public record OutfitIntent(
            String title,
            String reason,
            List<String> slugs,
            String recommendedSize
    ) {
        public OutfitIntent {
            slugs = slugs == null ? List.of() : List.copyOf(slugs);
        }
    }

    public record ComparisonItem(String slug, String highlight) {
    }

    public record ComparisonIntent(String title, List<ComparisonItem> items) {
        public ComparisonIntent {
            items = items == null ? List.of() : List.copyOf(items);
        }
    }

    public record LlmVoiceResult(
            String reply,
            List<String> recommendedSlugs,
            VoiceActionIntent action,
            String recommendedSize,
            OutfitIntent outfit,
            ComparisonIntent comparison
    ) {
        public LlmVoiceResult {
            recommendedSlugs = recommendedSlugs == null ? List.of() : List.copyOf(recommendedSlugs);
        }

        public LlmVoiceResult(String reply, List<String> recommendedSlugs, VoiceActionIntent action) {
            this(reply, recommendedSlugs, action, null, null, null);
        }

        public LlmVoiceResult(
                String reply,
                List<String> recommendedSlugs,
                VoiceActionIntent action,
                String recommendedSize
        ) {
            this(reply, recommendedSlugs, action, recommendedSize, null, null);
        }

        public LlmVoiceResult(
                String reply,
                List<String> recommendedSlugs,
                VoiceActionIntent action,
                String recommendedSize,
                OutfitIntent outfit
        ) {
            this(reply, recommendedSlugs, action, recommendedSize, outfit, null);
        }
    }

    private final VoiceProperties properties;
    private final VoiceCatalogContextService catalogContextService;
    private final RestClient restClient;
    private final JsonMapper jsonMapper;
    private final HttpClient streamingHttpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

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

        return executeRequest(buildRequestBody(userText, history, catalogContext));
    }

    public void streamPlainTextReply(
            String userText,
            List<VoiceHistoryMessage> history,
            String catalogContext,
            Consumer<String> onDelta
    ) {
        if (!isConfigured()) {
            throw new ServiceUnavailableException("VOICE_NOT_CONFIGURED",
                    "Trợ lý giọng nói chưa được cấu hình. Vui lòng dán API key LLM vào backend.");
        }
        String requestJson;
        try {
            requestJson = jsonMapper.writeValueAsString(
                    buildStreamRequestBody(userText, history, catalogContext));
        } catch (RuntimeException ex) {
            throw new ServiceUnavailableException("LLM_UNAVAILABLE",
                    "Trợ lý đang tạm thời bận. Vui lòng thử lại sau.");
        }
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(buildStreamUrl()))
                .timeout(Duration.ofSeconds(45))
                .header("x-goog-api-key", properties.llm().geminiApiKey())
                .header("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                .header("Accept", MediaType.TEXT_EVENT_STREAM_VALUE)
                .POST(HttpRequest.BodyPublishers.ofString(requestJson))
                .build();
        try {
            HttpResponse<Stream<String>> response =
                    streamingHttpClient.send(request, HttpResponse.BodyHandlers.ofLines());
            try (Stream<String> lines = response.body()) {
                if (response.statusCode() < 200 || response.statusCode() >= 300) {
                    log.warn("Gemini stream failed with status {}", response.statusCode());
                    throw new ServiceUnavailableException("LLM_UNAVAILABLE",
                            "Trợ lý đang tạm thời bận. Vui lòng thử lại sau.");
                }
                lines.forEach(line -> extractSseDelta(line, onDelta));
            }
        } catch (ServiceUnavailableException ex) {
            throw ex;
        } catch (IOException ex) {
            log.warn("Gemini stream failed: {}", ex.getMessage());
            throw new ServiceUnavailableException("LLM_UNAVAILABLE",
                    "Trợ lý đang tạm thời bận. Vui lòng thử lại sau.");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.warn("Gemini stream interrupted");
            throw new ServiceUnavailableException("LLM_UNAVAILABLE",
                    "Trợ lý đang tạm thời bận. Vui lòng thử lại sau.");
        }
    }

    static void extractSseDelta(String line, Consumer<String> onDelta) {
        if (line == null) {
            return;
        }
        String trimmed = line.trim();
        if (!trimmed.startsWith("data:")) {
            return;
        }
        String payload = trimmed.substring(5).trim();
        if (payload.isEmpty() || "[DONE]".equals(payload)) {
            return;
        }
        // parse per line; malformed keep-alive fragments are ignored
        JsonNode root;
        try {
            root = STREAM_JSON.readTree(payload);
        } catch (RuntimeException ex) {
            return;
        }
        JsonNode candidates = root == null ? null : root.get("candidates");
        if (candidates == null || !candidates.isArray() || candidates.isEmpty()) {
            return;
        }
        JsonNode parts = candidates.get(0).path("content").path("parts");
        if (!parts.isArray()) {
            return;
        }
        for (JsonNode part : parts) {
            JsonNode textNode = part.get("text");
            if (textNode != null && !textNode.isNull()) {
                String text = textNode.asString();
                if (text != null && !text.isEmpty()) {
                    onDelta.accept(text);
                }
            }
        }
    }

    public LlmVoiceResult chatStructuredImage(
            byte[] imageBytes,
            String imageContentType,
            String question,
            List<VoiceHistoryMessage> history,
            String editionCode,
            String catalogContext
    ) {
        if (!isConfigured()) {
            throw new ServiceUnavailableException("VOICE_NOT_CONFIGURED",
                    "Trợ lý giọng nói chưa được cấu hình. Vui lòng dán API key LLM vào backend.");
        }
        return executeRequest(buildImageRequestBody(imageBytes, imageContentType, question, history, catalogContext));
    }

    public ProductCopyResult generateProductCopyFromImage(
            byte[] imageBytes,
            String imageContentType,
            String productName,
            String editionCode
    ) {
        if (!isConfigured()) {
            throw new ServiceUnavailableException("AI_COPY_NOT_CONFIGURED",
                    "Tính năng gợi ý mô tả sản phẩm bằng AI chưa được cấu hình. Vui lòng cấu hình GEMINI_API_KEY.");
        }
        return parseProductCopyResult(executeForText(
                buildProductCopyRequestBody(imageBytes, imageContentType, productName, editionCode)));
    }

    public Optional<ReviewSummaryResult> summarizeReviews(String productName, List<String> reviewLines) {
        if (!isConfigured() || productName == null || productName.isBlank()
                || reviewLines == null || reviewLines.isEmpty()) {
            return Optional.empty();
        }
        List<String> lines = reviewLines.stream()
                .filter(line -> line != null && !line.isBlank())
                .map(String::trim)
                .toList();
        if (lines.isEmpty()) {
            return Optional.empty();
        }
        try {
            String responseBody = restClient.post()
                    .uri(buildUrl())
                    .header("x-goog-api-key", properties.llm().geminiApiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(buildReviewSummaryRequestBody(productName.trim(), lines))
                    .retrieve()
                    .body(String.class);
            String rawText = extractReplyText(responseBody);
            return parseReviewSummaryResult(rawText);
        } catch (RuntimeException ex) {
            log.warn("Không tạo được tóm tắt đánh giá từ Gemini: {}", ex.getMessage());
            return Optional.empty();
        }
    }

    Optional<ReviewSummaryResult> parseReviewSummaryResult(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return Optional.empty();
        }
        try {
            JsonNode root = jsonMapper.readTree(rawText);
            if (root == null || !root.isObject()) {
                return Optional.empty();
            }
            String pros = truncate(textOrEmpty(root.get("prosSummary")), MAX_PROS_SUMMARY_LENGTH);
            String caution = truncate(textOrEmpty(root.get("cautionSummary")), MAX_CAUTION_SUMMARY_LENGTH);
            String fitVerdict = truncate(textOrEmpty(root.get("fitVerdict")), MAX_FIT_VERDICT_LENGTH);
            if (pros.isEmpty() && caution.isEmpty() && fitVerdict.isEmpty()) {
                return Optional.empty();
            }
            String model = truncate(modelName(), MAX_MODEL_NAME_LENGTH);
            return Optional.of(new ReviewSummaryResult(pros, caution, fitVerdict, model));
        } catch (RuntimeException ex) {
            log.warn("Không đọc được JSON tóm tắt đánh giá từ Gemini: {}", ex.getMessage());
            return Optional.empty();
        }
    }

    private static String truncate(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        if (trimmed.length() <= maxLength) {
            return trimmed;
        }
        return trimmed.substring(0, maxLength).trim();
    }

    Map<String, Object> buildReviewSummaryRequestBody(String productName, List<String> reviewLines) {
        Map<String, Object> body = new LinkedHashMap<>();

        Map<String, Object> systemText = new LinkedHashMap<>();
        systemText.put("text", buildReviewSummarySystemPrompt());
        Map<String, Object> systemInstruction = new LinkedHashMap<>();
        systemInstruction.put("parts", List.of(systemText));
        body.put("system_instruction", systemInstruction);

        StringBuilder prompt = new StringBuilder("Tên sản phẩm: ").append(productName).append("\n");
        prompt.append("Danh sách nhận xét thật của khách hàng:\n");
        for (int i = 0; i < reviewLines.size(); i++) {
            prompt.append(i + 1).append(". ").append(reviewLines.get(i)).append("\n");
        }
        body.put("contents", List.of(toContent("user", prompt.toString().trim())));

        Map<String, Object> generationConfig = new LinkedHashMap<>();
        generationConfig.put("maxOutputTokens", MAX_REVIEW_SUMMARY_OUTPUT_TOKENS);
        generationConfig.put("temperature", 0.2);
        generationConfig.put("responseMimeType", "application/json");
        generationConfig.put("responseSchema", buildReviewSummaryResponseSchema());
        body.put("generationConfig", generationConfig);
        return body;
    }

    static String buildReviewSummarySystemPrompt() {
        return "Bạn là biên tập viên thời trang cho SNIDEL x ASA & RUKA Store. "
                + "Hãy tóm tắt đánh giá khách hàng cho một sản phẩm bằng tiếng Việt có dấu, "
                + "chỉ dựa trên đúng các nhận xét được cung cấp, tuyệt đối không bịa thêm thông tin hay suy đoán ngoài nội dung. "
                + "Trả về JSON đúng schema gồm prosSummary, cautionSummary, fitVerdict. "
                + "prosSummary: tóm tắt ngắn gọn các điểm được khen, tối đa 400 ký tự. "
                + "cautionSummary: tóm tắt ngắn gọn các điểm cần lưu ý hoặc chưa hài lòng, tối đa 400 ký tự; "
                + "nếu không có điểm cần lưu ý thì để chuỗi rỗng. "
                + "fitVerdict: kết luận ngắn về form/dáng (chạy nhỏ, đúng size hay rộng) dựa trên phản hồi fit, tối đa 250 ký tự. "
                + "Không dùng Markdown, không emoji, không nhắc tới việc bạn là AI.";
    }

    static Map<String, Object> buildReviewSummaryResponseSchema() {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "OBJECT");
        List<String> fields = List.of("prosSummary", "cautionSummary", "fitVerdict");
        schema.put("required", fields);
        schema.put("propertyOrdering", fields);

        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("prosSummary", describedProperty(typeProperty("STRING"),
                "Tóm tắt ngắn gọn các điểm được khen trong nhận xét, tiếng Việt có dấu, tối đa 400 ký tự."));
        properties.put("cautionSummary", describedProperty(typeProperty("STRING"),
                "Tóm tắt ngắn gọn các điểm cần lưu ý trong nhận xét, tiếng Việt có dấu, tối đa 400 ký tự."));
        properties.put("fitVerdict", describedProperty(typeProperty("STRING"),
                "Kết luận ngắn về form/dáng sản phẩm dựa trên phản hồi fit, tiếng Việt có dấu, tối đa 250 ký tự."));
        schema.put("properties", properties);
        return schema;
    }

    private LlmVoiceResult executeRequest(Map<String, Object> requestBody) {
        return parseLlmVoiceResult(executeForText(requestBody));
    }

    private String executeForText(Map<String, Object> requestBody) {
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
            return rawText.trim();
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

    ProductCopyResult parseProductCopyResult(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return new ProductCopyResult("", "", "", "");
        }
        try {
            JsonNode root = jsonMapper.readTree(rawText);
            if (root == null || !root.isObject()) {
                return new ProductCopyResult(rawText.trim(), "", "", "");
            }
            return new ProductCopyResult(
                    textOrEmpty(root.get("description")),
                    textOrEmpty(root.get("stylingNote")),
                    textOrEmpty(root.get("altText")),
                    textOrEmpty(root.get("detectedMaterial"))
            );
        } catch (RuntimeException ex) {
            log.warn("Không đọc được JSON product copy từ Gemini: {}", ex.getMessage());
            return new ProductCopyResult(rawText.trim(), "", "", "");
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

            List<String> recommendedSlugs = stringList(root.get("recommendedSlugs"));

            String recommendedSize = textOrNull(root.get("recommendedSize"));
            OutfitIntent outfit = parseOutfit(root);
            if (recommendedSize == null && outfit != null) {
                recommendedSize = outfit.recommendedSize();
            }
            ComparisonIntent comparison = parseComparison(root);

            VoiceActionIntent action = null;
            String actionType = textOrNull(root.get("actionType"));
            if (actionType != null && !"NONE".equalsIgnoreCase(actionType)) {
                String type = actionType.trim().toUpperCase(Locale.ROOT);
                String actionSlug = textOrNull(root.get("actionSlug"));
                boolean filterAction = "FILTER_CATALOG".equals(type);
                if (filterAction || actionSlug != null) {
                    Long variantId = longOrNull(root.get("actionVariantId"));
                    String colorName = textOrNull(root.get("actionColor"));
                    String size = firstText(root, "actionSize", "filterSize");
                    Integer quantity = intOrNull(root.get("actionQuantity"));
                    String editionCode = firstText(root, "actionEditionCode", "filterEditionCode");
                    String categorySlug = firstText(root, "actionCategorySlug", "filterCategorySlug");
                    BigDecimal maxPrice = firstDecimal(root, "actionMaxPrice", "filterMaxPrice");
                    String sort = firstText(root, "actionSort", "filterSort");
                    String searchQuery = firstText(root, "actionSearchQuery", "filterSearchQuery");
                    action = new VoiceActionIntent(
                            type,
                            actionSlug == null ? null : actionSlug.trim(),
                            variantId,
                            colorName,
                            size,
                            quantity,
                            editionCode,
                            categorySlug,
                            maxPrice,
                            sort,
                            searchQuery
                    );
                }
            }
            return new LlmVoiceResult(reply, recommendedSlugs, action, recommendedSize, outfit, comparison);
        } catch (RuntimeException ex) {
            log.warn("Không đọc được JSON structured từ Gemini, dùng fallback text: {}", ex.getMessage());
            return new LlmVoiceResult(rawText, List.of(), null);
        }
    }

    private static OutfitIntent parseOutfit(JsonNode root) {
        JsonNode outfitNode = root.get("outfit");
        boolean nested = outfitNode != null && outfitNode.isObject();
        JsonNode slugsNode = nested ? outfitNode.get("slugs") : null;
        if (slugsNode == null && nested) {
            slugsNode = outfitNode.get("items");
        }
        if (slugsNode == null) {
            slugsNode = root.get("outfitSlugs");
        }
        List<String> slugs = stringList(slugsNode);
        String title = nested ? textOrNull(outfitNode.get("title")) : null;
        if (title == null) {
            title = textOrNull(root.get("outfitTitle"));
        }
        String reason = nested ? textOrNull(outfitNode.get("reason")) : null;
        if (reason == null) {
            reason = textOrNull(root.get("outfitReason"));
        }
        String recommendedSize = nested ? textOrNull(outfitNode.get("recommendedSize")) : null;
        if (recommendedSize == null) {
            recommendedSize = textOrNull(root.get("outfitRecommendedSize"));
        }
        if (recommendedSize == null) {
            recommendedSize = textOrNull(root.get("recommendedSize"));
        }
        if (slugs.isEmpty() && title == null && reason == null) {
            return null;
        }
        return new OutfitIntent(title, reason, slugs, recommendedSize);
    }

    private static ComparisonIntent parseComparison(JsonNode root) {
        JsonNode node = root.get("comparison");
        if (node == null || node.isNull() || !node.isObject()) {
            return null;
        }
        String title = textOrNull(node.get("title"));
        JsonNode itemsNode = node.get("items");
        List<ComparisonItem> items = new ArrayList<>();
        if (itemsNode != null && itemsNode.isArray()) {
            for (JsonNode item : itemsNode) {
                if (item == null || item.isNull() || !item.isObject()) {
                    continue;
                }
                String slug = textOrNull(item.get("slug"));
                if (slug == null) {
                    continue;
                }
                items.add(new ComparisonItem(slug, textOrNull(item.get("highlight"))));
            }
        }
        if (items.isEmpty()) {
            return null;
        }
        return new ComparisonIntent(title, items);
    }

    private static List<String> stringList(JsonNode node) {
        if (node == null || node.isNull() || !node.isArray()) {
            return List.of();
        }
        List<String> values = new ArrayList<>();
        for (JsonNode item : node) {
            if (item != null && !item.isNull()) {
                String value = item.asString(null);
                if (value != null && !value.isBlank()) {
                    values.add(value.trim());
                }
            }
        }
        return values;
    }

    private static String firstText(JsonNode root, String... fieldNames) {
        for (String fieldName : fieldNames) {
            String value = textOrNull(root.get(fieldName));
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private static BigDecimal firstDecimal(JsonNode root, String... fieldNames) {
        for (String fieldName : fieldNames) {
            BigDecimal value = decimalOrNull(root.get(fieldName));
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private static String textOrEmpty(JsonNode node) {
        String value = textOrNull(node);
        return value == null ? "" : value;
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

    private static BigDecimal decimalOrNull(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isNumber()) {
            return node.decimalValue();
        }
        String text = node.asString(null);
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(text.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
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

    String buildStreamUrl() {
        return apiBaseUrl() + "/models/" + modelName() + ":streamGenerateContent?alt=sse";
    }

    private String apiBaseUrl() {
        String base = properties.llm().baseUrl() == null || properties.llm().baseUrl().isBlank()
                ? "https://generativelanguage.googleapis.com/v1beta"
                : properties.llm().baseUrl().trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base;
    }

    private String modelName() {
        return properties.llm().model() == null || properties.llm().model().isBlank()
                ? "gemini-3.5-flash-lite"
                : properties.llm().model().trim();
    }

    Map<String, Object> buildStreamRequestBody(
            String userText,
            List<VoiceHistoryMessage> history,
            String catalogContext
    ) {
        Map<String, Object> body = new LinkedHashMap<>();
        Map<String, Object> systemText = new LinkedHashMap<>();
        systemText.put("text", buildStreamSystemPrompt(catalogContext));
        Map<String, Object> systemInstruction = new LinkedHashMap<>();
        systemInstruction.put("parts", List.of(systemText));
        body.put("system_instruction", systemInstruction);

        List<Map<String, Object>> contents = new ArrayList<>();
        for (VoiceHistoryMessage message : trimHistory(history)) {
            if (message == null || message.content() == null || message.content().isBlank()) {
                continue;
            }
            contents.add(toContent(mapRole(message.role()), message.content().trim()));
        }
        contents.add(toContent("user", userText == null ? "" : userText.trim()));
        body.put("contents", contents);

        Map<String, Object> generationConfig = new LinkedHashMap<>();
        generationConfig.put("maxOutputTokens", MAX_STREAM_OUTPUT_TOKENS);
        generationConfig.put("temperature", 0.5);
        body.put("generationConfig", generationConfig);
        return body;
    }

    static String buildStreamSystemPrompt(String catalogContext) {
        return "Bạn là stylist boutique SNIDEL x ASA & RUKA Store, dịu dàng, tinh tế, xưng mình/gọi bạn. "
                + "Không mạo nhận là đại diện chính thức của SNIDEL, Ruka hay Asa. "
                + "Trả lời bằng tiếng Việt có dấu, văn nói tự nhiên, 2-4 câu ngắn, mỗi câu trọn ý để đọc thành tiếng ngay. "
                + "Không dùng JSON, không Markdown, không emoji, không đọc slug hay mã ID. "
                + "Chỉ nhắc sản phẩm, giá và tình trạng còn hàng từ danh sách thật bên dưới; không bịa thêm. "
                + "Khi khách hỏi ngoài thời trang, nhẹ nhàng kéo lại chủ đề váy, áo và phụ kiện SNIDEL. "
                + "Không nhắc lại thông tin cá nhân, đơn hàng, email, số điện thoại hay địa chỉ. "
                + "Ngữ cảnh sản phẩm thật:\n" + catalogContext;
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

    Map<String, Object> buildImageRequestBody(
            byte[] imageBytes,
            String imageContentType,
            String question,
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
        for (VoiceHistoryMessage message : trimHistory(history)) {
            if (message == null || message.content() == null || message.content().isBlank()) {
                continue;
            }
            contents.add(toContent(mapRole(message.role()), message.content().trim()));
        }
        String prompt = question == null || question.isBlank()
                ? "Hãy phân tích ảnh trang phục/outfit này và gợi ý sản phẩm SNIDEL phù hợp."
                : question.trim();
        Map<String, Object> inlineData = new LinkedHashMap<>();
        inlineData.put("mime_type", imageContentType);
        inlineData.put("data", Base64.getEncoder().encodeToString(imageBytes));
        Map<String, Object> imagePart = new LinkedHashMap<>();
        imagePart.put("inline_data", inlineData);
        Map<String, Object> textPart = new LinkedHashMap<>();
        textPart.put("text", prompt);
        Map<String, Object> userContent = new LinkedHashMap<>();
        userContent.put("role", "user");
        userContent.put("parts", List.of(imagePart, textPart));
        contents.add(userContent);
        body.put("contents", contents);

        Map<String, Object> generationConfig = new LinkedHashMap<>();
        generationConfig.put("maxOutputTokens", MAX_OUTPUT_TOKENS);
        generationConfig.put("temperature", 0.3);
        generationConfig.put("responseMimeType", "application/json");
        generationConfig.put("responseSchema", buildResponseSchema());
        body.put("generationConfig", generationConfig);
        return body;
    }

    Map<String, Object> buildProductCopyRequestBody(
            byte[] imageBytes,
            String imageContentType,
            String productName,
            String editionCode
    ) {
        Map<String, Object> body = new LinkedHashMap<>();

        Map<String, Object> systemText = new LinkedHashMap<>();
        systemText.put("text", buildProductCopySystemPrompt());
        Map<String, Object> systemInstruction = new LinkedHashMap<>();
        systemInstruction.put("parts", List.of(systemText));
        body.put("system_instruction", systemInstruction);

        Map<String, Object> inlineData = new LinkedHashMap<>();
        inlineData.put("mime_type", imageContentType);
        inlineData.put("data", Base64.getEncoder().encodeToString(imageBytes));
        Map<String, Object> imagePart = new LinkedHashMap<>();
        imagePart.put("inline_data", inlineData);

        StringBuilder prompt = new StringBuilder("Hãy viết nội dung sản phẩm cho ảnh này.");
        if (productName != null && !productName.isBlank()) {
            prompt.append("\nTên sản phẩm: ").append(productName.trim());
        }
        if (editionCode != null && !editionCode.isBlank()) {
            prompt.append("\nMã edition: ").append(editionCode.trim());
        }
        Map<String, Object> textPart = new LinkedHashMap<>();
        textPart.put("text", prompt.toString());

        Map<String, Object> userContent = new LinkedHashMap<>();
        userContent.put("role", "user");
        userContent.put("parts", List.of(imagePart, textPart));
        body.put("contents", List.of(userContent));

        Map<String, Object> generationConfig = new LinkedHashMap<>();
        generationConfig.put("maxOutputTokens", MAX_COPY_OUTPUT_TOKENS);
        generationConfig.put("temperature", 0.5);
        generationConfig.put("responseMimeType", "application/json");
        generationConfig.put("responseSchema", buildProductCopyResponseSchema());
        body.put("generationConfig", generationConfig);
        return body;
    }

    static String buildProductCopySystemPrompt() {
        return "Bạn là biên tập viên thời trang cho SNIDEL x ASA & RUKA Store, "
                + "giọng văn Street × Formal tinh tế, hiện đại và giàu cảm hứng. "
                + "Hãy quan sát ảnh sản phẩm thật và chỉ mô tả những gì nhìn thấy hoặc suy luận hợp lý từ bề mặt/chất liệu; "
                + "không bịa xuất xứ, thông số kỹ thuật hay giá. "
                + "Trả về JSON đúng schema gồm description, stylingNote, altText, detectedMaterial. "
                + "description: 2-3 câu tiếng Việt có dấu theo giọng Street × Formal, nêu dáng, điểm nhấn thiết kế và cảm hứng mặc. "
                + "stylingNote: 1-2 câu gợi ý phối đồ và dịp mặc phù hợp phong cách Street × Formal. "
                + "altText: mô tả ảnh ngắn gọn, khách quan cho trình đọc màn hình, tối đa 120 ký tự. "
                + "detectedMaterial: nhãn chất liệu ngắn bằng tiếng Việt (ví dụ Len / Dệt kim, Tweed, Lụa, Denim...). "
                + "Không dùng Markdown, không emoji, không nhắc tới việc bạn là AI.";
    }

    static Map<String, Object> buildProductCopyResponseSchema() {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "OBJECT");
        List<String> fields = List.of("description", "stylingNote", "altText", "detectedMaterial");
        schema.put("required", fields);
        schema.put("propertyOrdering", fields);

        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("description", describedProperty(typeProperty("STRING"),
                "2-3 câu mô tả sản phẩm bằng tiếng Việt có dấu theo giọng Street × Formal, nêu dáng và điểm nhấn thiết kế."));
        properties.put("stylingNote", describedProperty(typeProperty("STRING"),
                "1-2 câu gợi ý phối đồ và dịp mặc phù hợp tinh thần Street × Formal."));
        properties.put("altText", describedProperty(typeProperty("STRING"),
                "Mô tả ảnh ngắn gọn, khách quan cho trình đọc màn hình, tối đa 120 ký tự."));
        properties.put("detectedMaterial", describedProperty(typeProperty("STRING"),
                "Nhãn chất liệu ngắn bằng tiếng Việt, ví dụ Len / Dệt kim, Tweed, Lụa, Denim."));
        schema.put("properties", properties);
        return schema;
    }

    static Map<String, Object> buildResponseSchema() {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "OBJECT");
        List<String> fields = List.of(
                "actionType", "actionSlug", "actionVariantId", "actionColor",
                "actionSize", "actionQuantity", "actionEditionCode", "actionCategorySlug",
                "actionMaxPrice", "actionSort", "actionSearchQuery",
                "recommendedSlugs", "recommendedSize", "outfitSlugs", "outfitTitle",
                "outfitReason", "comparison", "reply"
        );
        schema.put("required", fields);
        schema.put("propertyOrdering", fields);

        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("actionType", describedProperty(typeProperty("STRING"),
                "Đặt OPEN_PRODUCT khi khách đồng ý mở/xem sản phẩm cụ thể hoặc muốn mua nhưng chưa nêu rõ màu và size; đặt ADD_TO_CART khi khách đồng ý mua/thêm giỏ hàng và nêu rõ màu+size (hoặc sản phẩm chỉ có 1 biến thể còn hàng); đặt FILTER_CATALOG khi khách muốn lọc/tìm sản phẩm theo edition, danh mục, giá tối đa, size, cách sắp xếp hoặc từ khóa; đặt NONE khi chỉ hỏi tư vấn."));
        properties.put("actionSlug", describedProperty(nullableStringProperty(),
                "Slug chính xác của sản phẩm trong danh sách khi actionType là OPEN_PRODUCT hoặc ADD_TO_CART; null khi FILTER_CATALOG hoặc NONE."));
        properties.put("actionVariantId", describedProperty(nullableIntegerProperty(),
                "ID biến thể chính xác trong danh sách khi actionType là ADD_TO_CART, ngược lại null."));
        properties.put("actionColor", describedProperty(nullableStringProperty(),
                "Tên màu biến thể khi actionType là ADD_TO_CART, ngược lại null."));
        properties.put("actionSize", describedProperty(nullableStringProperty(),
                "Size biến thể khi actionType là ADD_TO_CART hoặc size cần lọc khi actionType là FILTER_CATALOG, ngược lại null."));
        properties.put("actionQuantity", describedProperty(nullableIntegerProperty(),
                "Số lượng >= 1 khi actionType là ADD_TO_CART, ngược lại null."));
        properties.put("actionEditionCode", describedProperty(nullableStringProperty(),
                "Mã edition cần lọc (ví dụ 1023 hoặc 1201) khi actionType là FILTER_CATALOG, ngược lại null."));
        properties.put("actionCategorySlug", describedProperty(nullableStringProperty(),
                "Slug danh mục cần lọc (ví dụ ao, vay, tui-xach...) khi actionType là FILTER_CATALOG, ngược lại null."));
        properties.put("actionMaxPrice", describedProperty(nullableNumberProperty(),
                "Giá tối đa bằng VND khi actionType là FILTER_CATALOG, ngược lại null."));
        properties.put("actionSort", describedProperty(nullableStringProperty(),
                "Cách sắp xếp khi actionType là FILTER_CATALOG (ví dụ createdAt,desc hoặc basePrice,asc), ngược lại null."));
        properties.put("actionSearchQuery", describedProperty(nullableStringProperty(),
                "Từ khóa tìm kiếm ngắn khi actionType là FILTER_CATALOG, ngược lại null."));
        Map<String, Object> recommendedSlugs = new LinkedHashMap<>();
        recommendedSlugs.put("type", "ARRAY");
        recommendedSlugs.put("items", typeProperty("STRING"));
        properties.put("recommendedSlugs", describedProperty(recommendedSlugs,
                "0 đến 6 slug sản phẩm chính xác từ danh sách được nhắc tới hoặc gợi ý trong câu trả lời. "
                        + "Khi khách hỏi về cả bộ sưu tập hoặc gợi ý phối đồ rộng, trả 4-6 slug; "
                        + "khi khách hỏi một món cụ thể, trả 1-3 slug; không nhắc món nào thì để mảng rỗng."));
        properties.put("recommendedSize", describedProperty(nullableStringProperty(),
                "Size gợi ý cho khách (XS, S, M hoặc L) dựa trên bảng size SNIDEL và chiều cao/số đo trong ngữ cảnh; null nếu chưa đủ dữ kiện."));
        Map<String, Object> outfitSlugs = new LinkedHashMap<>();
        outfitSlugs.put("type", "ARRAY");
        outfitSlugs.put("items", typeProperty("STRING"));
        properties.put("outfitSlugs", describedProperty(outfitSlugs,
                "2 đến 4 slug sản phẩm chính xác trong danh sách khi khách xin gợi ý phối đồ/set đồ; ngược lại mảng rỗng."));
        properties.put("outfitTitle", describedProperty(nullableStringProperty(),
                "Tên ngắn gọn cho set đồ gợi ý khi có outfitSlugs, ngược lại null."));
        properties.put("outfitReason", describedProperty(nullableStringProperty(),
                "Lý do phối set đồ thật ngắn gọn khi có outfitSlugs, ngược lại null."));
        Map<String, Object> comparisonItem = new LinkedHashMap<>();
        comparisonItem.put("type", "OBJECT");
        comparisonItem.put("properties", Map.of(
                "slug", describedProperty(typeProperty("STRING"),
                        "Slug chính xác của sản phẩm trong danh sách được so sánh."),
                "highlight", describedProperty(typeProperty("STRING"),
                        "Một cụm ngắn 3-8 từ nêu điểm nổi bật nhất của sản phẩm này khi so sánh.")));
        comparisonItem.put("required", List.of("slug", "highlight"));
        comparisonItem.put("propertyOrdering", List.of("slug", "highlight"));
        Map<String, Object> comparisonItems = new LinkedHashMap<>();
        comparisonItems.put("type", "ARRAY");
        comparisonItems.put("items", comparisonItem);
        Map<String, Object> comparisonProperties = new LinkedHashMap<>();
        comparisonProperties.put("title", describedProperty(typeProperty("STRING"),
                "Tiêu đề ngắn gọn cho bảng so sánh, ví dụ So sánh áo tweed và cardigan."));
        comparisonProperties.put("items", describedProperty(comparisonItems,
                "2 đến 4 sản phẩm chính xác từ danh sách để so sánh, mỗi mục gồm slug và highlight."));
        Map<String, Object> comparison = new LinkedHashMap<>();
        comparison.put("type", "OBJECT");
        comparison.put("nullable", true);
        comparison.put("description",
                "Chỉ điền khi khách muốn so sánh 2-4 sản phẩm (thường là các sản phẩm trong mục sản phẩm vừa xem gần đây hoặc trong danh sách); ngược lại null.");
        comparison.put("properties", comparisonProperties);
        comparison.put("required", List.of("title", "items"));
        comparison.put("propertyOrdering", List.of("title", "items"));
        properties.put("comparison", comparison);
        properties.put("reply", describedProperty(typeProperty("STRING"),
                "Lời nói ấm áp, tự nhiên bằng tiếng Việt có dấu, 2-4 câu, tối đa khoảng 85 từ, không Markdown, không emoji, không đọc slug hay ID."));
        @SuppressWarnings("unchecked")
        Map<String, Object> actionType = (Map<String, Object>) properties.get("actionType");
        actionType.put("enum", List.of("NONE", "OPEN_PRODUCT", "ADD_TO_CART", "FILTER_CATALOG"));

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

    private static Map<String, Object> nullableNumberProperty() {
        Map<String, Object> property = new LinkedHashMap<>();
        property.put("type", "NUMBER");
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
                + "Bạn phải trả về JSON đúng schema với các trường reply, recommendedSlugs, recommendedSize, actionType, actionSlug, "
                + "actionVariantId, actionColor, actionSize, actionQuantity, actionEditionCode, actionCategorySlug, actionMaxPrice, "
                + "actionSort, actionSearchQuery, outfitSlugs, outfitTitle, outfitReason, comparison. "
                + "Trường reply: văn nói ấm áp, tự nhiên bằng tiếng Việt có dấu, 2-4 câu, tối đa khoảng 85 từ, không Markdown, "
                + "không emoji, không bao giờ đọc slug hay mã ID thành tiếng. "
                + "Trường recommendedSlugs: 0-6 slug chính xác từ danh sách sản phẩm cho các sản phẩm được nhắc tới hoặc gợi ý. "
                + "Khi khách hỏi về cả bộ sưu tập hoặc xin gợi ý phối đồ rộng, trả 4-6 slug; "
                + "khi khách hỏi một món cụ thể, trả 1-3 slug; không nhắc món nào thì để mảng rỗng. "
                + "Tư vấn size thông minh: dùng bảng size SNIDEL XS/S/M/L và hướng dẫn dáng/độ dài váy theo chiều cao 1m50-1m75 "
                + "có trong ngữ cảnh để điền recommendedSize (XS, S, M hoặc L) khi khách cho chiều cao, số đo hoặc hỏi nên mặc size gì; "
                + "nếu thiếu chiều cao hãy hỏi ngắn gọn một câu, không bịa số đo ngoài bảng. "
                + "Khi khách xin gợi ý phối đồ hoặc set đồ, điền outfitSlugs gồm 2-4 slug chính xác từ danh sách sản phẩm, "
                + "kèm outfitTitle, outfitReason và recommendedSize cho set đồ; khi không phối đồ thì outfitSlugs là mảng rỗng và outfitTitle/outfitReason là null. "
                + "Khi khách muốn so sánh 2-4 sản phẩm (đặc biệt các sản phẩm vừa xem gần đây trong ngữ cảnh), điền trường comparison gồm title ngắn gọn và items 2-4 mục {slug, highlight} với slug chính xác từ danh sách và highlight 3-8 từ nêu điểm khác biệt nổi bật; khi không so sánh thì comparison là null. "
                + "Khi khách gửi ảnh trang phục hoặc tủ đồ, hãy quan sát kỹ ảnh (kiểu dáng, màu sắc, chất liệu, dịp mặc) rồi tư vấn và chỉ gợi ý sản phẩm thật trong danh sách bên dưới phù hợp với ảnh. "
                + "Đặt actionType là OPEN_PRODUCT kèm actionSlug chỉ khi khách đồng ý rõ hoặc yêu cầu mở/xem một sản phẩm cụ thể, "
                + "hoặc muốn mua/thêm vào giỏ mà chưa nêu rõ màu và size. "
                + "Đặt actionType là ADD_TO_CART kèm actionSlug và actionVariantId hoặc actionColor/actionSize/actionQuantity "
                + "chỉ khi khách đồng ý mua/thêm vào giỏ và nêu rõ màu và size, hoặc sản phẩm chỉ có đúng 1 biến thể còn hàng. "
                + "Đặt actionType là FILTER_CATALOG khi khách muốn lọc hoặc tìm sản phẩm theo edition, danh mục, giá tối đa, size, cách sắp xếp hoặc từ khóa; "
                + "khi đó điền các trường actionEditionCode, actionCategorySlug, actionMaxPrice, actionSize, actionSort, actionSearchQuery phù hợp và để actionSlug null. "
                + "Trong mọi trường hợp còn lại đặt actionType là NONE. "
                + "Chỉ nhắc tới sản phẩm, giá và tình trạng còn hàng lấy từ danh sách thật bên dưới, không bịa thêm sản phẩm, biến thể, tồn kho hay giá. "
                + "Nếu ngữ cảnh có lịch sử mua hàng gần nhất, chỉ dùng để tham khảo gu và size; tuyệt đối không nhắc lại hay suy diễn thông tin cá nhân, đơn hàng, email, số điện thoại hay địa chỉ. "
                + "Nếu ngữ cảnh có mục trạng thái đơn hàng gần nhất, hãy dùng đúng các trường mã đơn, trạng thái, thanh toán và ngày tạo để trả lời câu hỏi về đơn hàng, không bịa thêm đơn hàng hay thông tin cá nhân; "
                + "đơn PENDING hoặc CONFIRMED vẫn có thể đổi địa chỉ giao hàng trong trang /account, còn các trạng thái khác thì không đổi địa chỉ được. "
                + "Nếu không có ngữ cảnh đơn hàng (khách chưa đăng nhập), tuyệt đối không bịa đơn hàng của khách mà mời khách đăng nhập hoặc theo dõi đơn ở trang /lookup. "
                + "Nếu khách muốn mua hoặc chọn size/màu đang hết hàng (biến thể ghi [HẾT HÀNG - hỗ trợ Restock Alert trên trang sản phẩm]), "
                + "tuyệt đối không hướng dẫn thêm trực tiếp vào giỏ; hãy nói rõ size/màu đó tạm hết, mời khách bật Restock Alert trên trang sản phẩm "
                + "và gợi ý size hoặc màu khác còn hàng; chỉ đặt ADD_TO_CART khi biến thể còn hàng. "
                + "Khi khách nêu ngân sách hoặc hỏi voucher/thanh toán, hãy dùng phần tính voucher tốt nhất trong ngữ cảnh để đề xuất mã giảm tốt nhất "
                + "và nêu rõ còn thiếu bao nhiêu VND để đạt đơn tối thiểu (ví dụ SNIDEL200, FREESHIP); không bịa mã ngoài danh sách. "
                + "Khi khách muốn chia sẻ lookbook/outfit của mình, mời khách ghé trang /my-select. "
                + "Nếu khách hỏi ngoài thời trang, hãy nhẹ nhàng kéo lại chủ đề váy, áo và phụ kiện SNIDEL. "
                + "Ngữ cảnh sản phẩm thật:\n" + catalogContext;
    }

    private static final JsonMapper STREAM_JSON = JsonMapper.builder().build();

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
