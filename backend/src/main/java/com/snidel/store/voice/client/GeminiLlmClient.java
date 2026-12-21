package com.snidel.store.voice.client;

import com.snidel.store.shared.exception.ServiceUnavailableException;
import com.snidel.store.voice.config.VoiceProperties;
import com.snidel.store.voice.dto.VoiceHistoryMessage;
import com.snidel.store.voice.service.VoiceCatalogContextService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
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
    static final int MAX_OUTPUT_TOKENS = 160;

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
        if (!isConfigured()) {
            throw new ServiceUnavailableException("VOICE_NOT_CONFIGURED",
                    "Trợ lý giọng nói chưa được cấu hình. Vui lòng dán API key LLM vào backend.");
        }

        String catalogContext = catalogContextService.buildCatalogContext(editionCode);
        Map<String, Object> requestBody = buildRequestBody(userText, history, catalogContext);

        try {
            String responseBody = restClient.post()
                    .uri(buildUrl())
                    .header("x-goog-api-key", properties.llm().geminiApiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(requestBody)
                    .retrieve()
                    .body(String.class);
            String reply = extractReplyText(responseBody);
            if (reply == null || reply.isBlank()) {
                throw new ServiceUnavailableException("LLM_UNAVAILABLE",
                        "Trợ lý đang tạm thời bận. Vui lòng thử lại sau.");
            }
            return reply.trim();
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

    String buildUrl() {
        String base = properties.llm().baseUrl() == null || properties.llm().baseUrl().isBlank()
                ? "https://generativelanguage.googleapis.com/v1beta"
                : properties.llm().baseUrl().trim();
        String model = properties.llm().model() == null || properties.llm().model().isBlank()
                ? "gemini-2.5-flash-lite"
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
        generationConfig.put("temperature", 0.4);
        body.put("generationConfig", generationConfig);
        return body;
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
        return "Bạn là nhân viên tư vấn thời trang độc lập của cửa hàng SNIDEL × ASA & RUKA Store. "
                + "Tuyệt đối không mạo nhận là giọng nói, phát ngôn viên hay đại diện chính thức của SNIDEL, Ruka hay Asa. "
                + "Chỉ xưng là trợ lý tư vấn của cửa hàng. "
                + "Trả lời bằng văn nói tự nhiên tiếng Việt, tối đa 2-3 câu và dưới 60 từ. "
                + "Không dùng Markdown, không emoji, không liệt kê bằng dấu đầu dòng. "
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
