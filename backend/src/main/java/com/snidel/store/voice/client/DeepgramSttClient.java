package com.snidel.store.voice.client;

import com.snidel.store.shared.exception.ServiceUnavailableException;
import com.snidel.store.voice.config.VoiceProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.util.List;

@Slf4j
@Component
public class DeepgramSttClient implements SttProvider {

    static final List<String> KEYTERMS = List.of(
            "SNIDEL", "ASA", "RUKA", "greige", "ivory", "mocha", "blush", "lavender",
            "tweed", "satin", "cardigan", "xếp ly", "tuyn"
    );

    private final VoiceProperties properties;
    private final RestClient restClient;
    private final JsonMapper jsonMapper;

    public DeepgramSttClient(VoiceProperties properties, RestClient.Builder restClientBuilder, JsonMapper jsonMapper) {
        this.properties = properties;
        this.restClient = restClientBuilder.build();
        this.jsonMapper = jsonMapper;
    }

    @Override
    public String providerName() {
        return "deepgram";
    }

    @Override
    public boolean isConfigured() {
        return properties.stt() != null && properties.stt().deepgramConfigured();
    }

    @Override
    public String transcribe(byte[] audioBytes, String contentType) {
        if (!isConfigured()) {
            throw new ServiceUnavailableException("VOICE_NOT_CONFIGURED",
                    "Dịch vụ nhận diện giọng nói chưa được cấu hình.");
        }
        try {
            String body = restClient.post()
                    .uri(buildUrl())
                    .header(HttpHeaders.AUTHORIZATION, "Token " + properties.stt().deepgramApiKey())
                    .contentType(resolveContentType(contentType))
                    .body(audioBytes)
                    .retrieve()
                    .body(String.class);
            JsonNode root = jsonMapper.readTree(body);
            JsonNode channels = root.path("results").path("channels");
            if (!channels.isArray() || channels.isEmpty()) {
                throw new ServiceUnavailableException("STT_UNAVAILABLE",
                        "Không nhận diện được giọng nói. Vui lòng thử lại.");
            }
            JsonNode alternatives = channels.get(0).path("alternatives");
            if (!alternatives.isArray() || alternatives.isEmpty()) {
                throw new ServiceUnavailableException("STT_UNAVAILABLE",
                        "Không nhận diện được giọng nói. Vui lòng thử lại.");
            }
            JsonNode transcriptNode = alternatives.get(0).get("transcript");
            String transcript = transcriptNode == null || transcriptNode.isNull()
                    ? null
                    : transcriptNode.asString();
            if (transcript == null || transcript.isBlank()) {
                throw new ServiceUnavailableException("STT_UNAVAILABLE",
                        "Không nhận diện được giọng nói. Vui lòng thử lại.");
            }
            return transcript.trim();
        } catch (ServiceUnavailableException ex) {
            throw ex;
        } catch (RestClientResponseException ex) {
            log.warn("Deepgram STT failed with status {} ({}), falling back if possible",
                    ex.getStatusCode(), providerName());
            throw new ServiceUnavailableException("STT_UNAVAILABLE",
                    "Nhận diện giọng nói tạm thời không khả dụng. Vui lòng thử lại sau.");
        } catch (RuntimeException ex) {
            log.warn("Deepgram STT failed: {}", ex.getMessage());
            throw new ServiceUnavailableException("STT_UNAVAILABLE",
                    "Nhận diện giọng nói tạm thời không khả dụng. Vui lòng thử lại sau.");
        }
    }

    URI buildUrl() {
        UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(properties.stt().deepgramUrl())
                .queryParam("model", "nova-3")
                .queryParam("language", "multi")
                .queryParam("smart_format", "true");
        for (String term : KEYTERMS) {
            builder.queryParam("keyterm", term);
        }
        return builder.build().encode().toUri();
    }

    private MediaType resolveContentType(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
        try {
            return MediaType.parseMediaType(contentType);
        } catch (RuntimeException ex) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
    }
}
