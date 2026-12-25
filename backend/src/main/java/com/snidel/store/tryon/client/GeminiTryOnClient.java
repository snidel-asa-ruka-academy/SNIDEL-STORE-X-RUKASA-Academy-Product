package com.snidel.store.tryon.client;

import com.snidel.store.shared.exception.ServiceUnavailableException;
import com.snidel.store.voice.config.VoiceProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Component
public class GeminiTryOnClient {

    static final String DEFAULT_MODEL = "gemini-nano-banana-2.1";
    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    static final Duration READ_TIMEOUT = Duration.ofSeconds(25);

    public record TryOnImageResult(
            String resultImageDataUrl,
            String stylingCaption
    ) {
    }

    private final VoiceProperties properties;
    private final RestClient restClient;
    private final JsonMapper jsonMapper;
    private final String model;

    public GeminiTryOnClient(
            VoiceProperties properties,
            RestClient.Builder restClientBuilder,
            JsonMapper jsonMapper,
            @Value("${app.tryon.model:" + DEFAULT_MODEL + "}") String model
    ) {
        this.properties = properties;
        this.model = model == null || model.isBlank() ? DEFAULT_MODEL : model.trim();
        this.jsonMapper = jsonMapper;
        this.restClient = buildRestClient(restClientBuilder);
    }

    private static RestClient buildRestClient(RestClient.Builder restClientBuilder) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(READ_TIMEOUT);
        return restClientBuilder.requestFactory(requestFactory).build();
    }

    public boolean isConfigured() {
        return properties != null
                && properties.llm() != null
                && properties.llm().geminiApiKey() != null
                && !properties.llm().geminiApiKey().isBlank();
    }

    public TryOnImageResult generate(
            byte[] personImageBytes,
            String personContentType,
            String productName,
            String productDescription,
            String editionCode
    ) {
        if (!isConfigured()) {
            throw new ServiceUnavailableException("TRYON_NOT_CONFIGURED",
                    "Tính năng thử đồ ảo chưa được cấu hình. Vui lòng cấu hình GEMINI_API_KEY.");
        }
        try {
            String responseBody = restClient.post()
                    .uri(buildUrl())
                    .header("x-goog-api-key", properties.llm().geminiApiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(buildRequestBody(
                            personImageBytes, personContentType, productName, productDescription, editionCode))
                    .retrieve()
                    .body(String.class);
            return parseResponse(responseBody);
        } catch (ServiceUnavailableException ex) {
            throw ex;
        } catch (RestClientResponseException ex) {
            log.warn("Gemini try-on failed with status {} body: {}",
                    ex.getStatusCode(), snippet(ex.getResponseBodyAsString(), 300));
            throw new ServiceUnavailableException("TRYON_GENERATION_FAILED",
                    "Không thể tạo ảnh thử đồ lúc này. Vui lòng thử lại sau.");
        } catch (RuntimeException ex) {
            log.warn("Gemini try-on failed: {}", ex.getMessage());
            throw new ServiceUnavailableException("TRYON_GENERATION_FAILED",
                    "Không thể tạo ảnh thử đồ lúc này. Vui lòng thử lại sau.");
        }
    }

    String buildUrl() {
        String base = properties.llm().baseUrl() == null || properties.llm().baseUrl().isBlank()
                ? "https://generativelanguage.googleapis.com/v1beta"
                : properties.llm().baseUrl().trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base + "/models/" + model + ":generateContent";
    }

    Map<String, Object> buildRequestBody(
            byte[] personImageBytes,
            String personContentType,
            String productName,
            String productDescription,
            String editionCode
    ) {
        Map<String, Object> body = new LinkedHashMap<>();

        Map<String, Object> inlineData = new LinkedHashMap<>();
        inlineData.put("mime_type", personContentType);
        inlineData.put("data", Base64.getEncoder().encodeToString(personImageBytes));
        Map<String, Object> imagePart = new LinkedHashMap<>();
        imagePart.put("inline_data", inlineData);
        Map<String, Object> textPart = new LinkedHashMap<>();
        textPart.put("text", buildPrompt(productName, productDescription, editionCode));

        Map<String, Object> userContent = new LinkedHashMap<>();
        userContent.put("role", "user");
        userContent.put("parts", List.of(imagePart, textPart));
        body.put("contents", List.of(userContent));

        Map<String, Object> generationConfig = new LinkedHashMap<>();
        generationConfig.put("responseModalities", List.of("TEXT", "IMAGE"));
        body.put("generationConfig", generationConfig);
        return body;
    }

    static String buildPrompt(String productName, String productDescription, String editionCode) {
        StringBuilder prompt = new StringBuilder(
                "Bạn là nhiếp ảnh gia thời trang cho SNIDEL x ASA & RUKA Store. "
                        + "Hãy tạo ảnh thử đồ ảo (virtual try-on) từ ảnh người dùng gửi kèm: "
                        + "giữ nguyên khuôn mặt, tóc, dáng người và tư thế của người trong ảnh, "
                        + "chỉ thay trang phục hiện tại bằng sản phẩm được mô tả bên dưới. "
                        + "Ánh sáng studio mềm, nền trung tính, phong cách Street × Formal tinh tế. "
                        + "Không thêm chữ, watermark hay logo. "
                        + "Kèm một câu tiếng Việt ngắn gọn gợi ý phối đồ cho sản phẩm này.");
        if (productName != null && !productName.isBlank()) {
            prompt.append("\nTên sản phẩm: ").append(productName.trim());
        }
        if (productDescription != null && !productDescription.isBlank()) {
            prompt.append("\nMô tả sản phẩm: ").append(productDescription.trim());
        }
        if (editionCode != null && !editionCode.isBlank()) {
            prompt.append("\nMã edition: ").append(editionCode.trim());
        }
        return prompt.toString();
    }

    TryOnImageResult parseResponse(String responseBody) {
        if (responseBody == null || responseBody.isBlank()) {
            throw generationFailed();
        }
        try {
            JsonNode root = jsonMapper.readTree(responseBody);
            JsonNode candidates = root == null ? null : root.get("candidates");
            if (candidates == null || !candidates.isArray() || candidates.isEmpty()) {
                throw generationFailed();
            }
            JsonNode parts = candidates.get(0).path("content").path("parts");
            if (!parts.isArray()) {
                throw generationFailed();
            }
            String imageDataUrl = null;
            StringBuilder caption = new StringBuilder();
            for (JsonNode part : parts) {
                JsonNode inline = part.get("inlineData");
                if (inline == null || inline.isNull()) {
                    inline = part.get("inline_data");
                }
                if (inline != null && !inline.isNull()) {
                    String mimeType = textOrNull(inline.get("mimeType"));
                    if (mimeType == null) {
                        mimeType = textOrNull(inline.get("mime_type"));
                    }
                    String data = textOrNull(inline.get("data"));
                    if (data != null) {
                        String safeMimeType = mimeType == null ? "image/png" : mimeType;
                        imageDataUrl = "data:" + safeMimeType + ";base64," + data;
                    }
                }
                JsonNode textNode = part.get("text");
                if (textNode != null && !textNode.isNull()) {
                    String text = textNode.asString(null);
                    if (text != null && !text.isBlank()) {
                        if (!caption.isEmpty()) {
                            caption.append(" ");
                        }
                        caption.append(text.trim());
                    }
                }
            }
            if (imageDataUrl == null) {
                throw generationFailed();
            }
            return new TryOnImageResult(imageDataUrl, caption.isEmpty() ? null : caption.toString());
        } catch (ServiceUnavailableException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            log.warn("Không đọc được phản hồi Gemini try-on: {}", ex.getMessage());
            throw generationFailed();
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

    private static String snippet(String body, int maxLength) {
        if (body == null) {
            return "";
        }
        String trimmed = body.trim();
        return trimmed.length() <= maxLength ? trimmed : trimmed.substring(0, maxLength) + "...";
    }

    private static ServiceUnavailableException generationFailed() {
        return new ServiceUnavailableException(
                "TRYON_GENERATION_FAILED",
                "Không thể tạo ảnh thử đồ lúc này. Vui lòng thử lại sau.");
    }
}
