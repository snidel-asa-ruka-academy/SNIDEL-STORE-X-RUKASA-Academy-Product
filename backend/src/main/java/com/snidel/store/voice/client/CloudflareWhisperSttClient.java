package com.snidel.store.voice.client;

import com.snidel.store.shared.exception.ServiceUnavailableException;
import com.snidel.store.voice.config.VoiceProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Slf4j
@Component
public class CloudflareWhisperSttClient implements SttProvider {

    private final VoiceProperties properties;
    private final RestClient restClient;
    private final JsonMapper jsonMapper;

    public CloudflareWhisperSttClient(
            VoiceProperties properties,
            RestClient.Builder restClientBuilder,
            JsonMapper jsonMapper
    ) {
        this.properties = properties;
        this.restClient = restClientBuilder.build();
        this.jsonMapper = jsonMapper;
    }

    @Override
    public String providerName() {
        return "cloudflare";
    }

    @Override
    public boolean isConfigured() {
        return properties.stt() != null && properties.stt().cloudflareConfigured();
    }

    @Override
    public String transcribe(byte[] audioBytes, String contentType) {
        if (!isConfigured()) {
            throw new ServiceUnavailableException("VOICE_NOT_CONFIGURED",
                    "Dịch vụ nhận diện giọng nói chưa được cấu hình.");
        }
        try {
            MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
            String filename = filenameFor(contentType);
            ByteArrayResource audioPart = new ByteArrayResource(audioBytes) {
                @Override
                public String getFilename() {
                    return filename;
                }
            };
            form.add("file", audioPart);

            String body = restClient.post()
                    .uri(properties.stt().cloudflareBaseUrl()
                            + "/accounts/" + properties.stt().cloudflareAccountId()
                            + "/ai/run/@cf/openai/whisper-large-v3-turbo")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.stt().cloudflareApiToken())
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(form)
                    .retrieve()
                    .body(String.class);

            JsonNode root = jsonMapper.readTree(body);
            JsonNode textNode = root.path("result").get("text");
            if (textNode == null || textNode.isNull()) {
                textNode = root.get("text");
            }
            String text = textNode == null || textNode.isNull() ? null : textNode.asString();
            if (text == null || text.isBlank()) {
                throw new ServiceUnavailableException("STT_UNAVAILABLE",
                        "Không nhận diện được giọng nói. Vui lòng thử lại.");
            }
            return text.trim();
        } catch (ServiceUnavailableException ex) {
            throw ex;
        } catch (RestClientResponseException ex) {
            log.warn("Cloudflare Whisper STT failed with status {} ({})",
                    ex.getStatusCode(), providerName());
            throw new ServiceUnavailableException("STT_UNAVAILABLE",
                    "Nhận diện giọng nói tạm thời không khả dụng. Vui lòng thử lại sau.");
        } catch (RuntimeException ex) {
            log.warn("Cloudflare Whisper STT failed: {}", ex.getMessage());
            throw new ServiceUnavailableException("STT_UNAVAILABLE",
                    "Nhận diện giọng nói tạm thời không khả dụng. Vui lòng thử lại sau.");
        }
    }

    private String filenameFor(String contentType) {
        if (contentType != null) {
            String lower = contentType.toLowerCase(java.util.Locale.ROOT);
            if (lower.contains("webm")) {
                return "audio.webm";
            }
            if (lower.contains("mpeg") || lower.contains("mp3")) {
                return "audio.mp3";
            }
            if (lower.contains("wav")) {
                return "audio.wav";
            }
            if (lower.contains("ogg")) {
                return "audio.ogg";
            }
            if (lower.contains("mp4") || lower.contains("m4a")) {
                return "audio.m4a";
            }
        }
        return "audio.bin";
    }
}
