package com.snidel.store.voice.client;

import com.snidel.store.shared.exception.ServiceUnavailableException;
import com.snidel.store.voice.config.VoiceProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@Component
public class ElevenLabsTtsClient {

    static final int BUFFER_SIZE = 4096;

    private final VoiceProperties properties;
    private final HttpClient httpClient;
    private final JsonMapper jsonMapper;

    public ElevenLabsTtsClient(VoiceProperties properties, HttpClient httpClient, JsonMapper jsonMapper) {
        this.properties = properties;
        this.httpClient = httpClient;
        this.jsonMapper = jsonMapper;
    }

    public boolean isConfigured() {
        return properties.tts() != null
                && properties.tts().elevenLabsApiKey() != null
                && !properties.tts().elevenLabsApiKey().isBlank();
    }

    public StreamingResponseBody synthesize(String text) {
        InputStream upstream = openStream(text);
        return outputStream -> {
            try (InputStream in = upstream) {
                byte[] buffer = new byte[BUFFER_SIZE];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    if (read > 0) {
                        outputStream.write(buffer, 0, read);
                    }
                }
                outputStream.flush();
            } catch (IOException ex) {
                log.warn("ElevenLabs stream bị gián đoạn: {}", ex.getMessage());
            }
        };
    }

    InputStream openStream(String text) {
        if (!isConfigured()) {
            throw new ServiceUnavailableException("VOICE_NOT_CONFIGURED",
                    "Giọng đọc chưa được cấu hình. Vui lòng dán API key TTS vào backend.");
        }
        String base = properties.tts().baseUrl() == null || properties.tts().baseUrl().isBlank()
                ? "https://api.elevenlabs.io/v1"
                : properties.tts().baseUrl().trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        String voiceId = properties.tts().voiceId() == null || properties.tts().voiceId().isBlank()
                ? "EXAVITQu4vr4xnSDxMaL"
                : properties.tts().voiceId().trim();
        String modelId = properties.tts().modelId() == null || properties.tts().modelId().isBlank()
                ? "eleven_flash_v2_5"
                : properties.tts().modelId().trim();

        String uri = base + "/text-to-speech/" + voiceId + "/stream?optimize_streaming_latency=3";

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("text", text);
        payload.put("model_id", modelId);

        String jsonBody;
        try {
            jsonBody = jsonMapper.writeValueAsString(payload);
        } catch (RuntimeException ex) {
            throw new ServiceUnavailableException("TTS_UNAVAILABLE",
                    "Giọng đọc tạm thời không khả dụng. Vui lòng thử lại sau.");
        }

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(uri))
                .timeout(Duration.ofSeconds(30))
                .header("xi-api-key", properties.tts().elevenLabsApiKey())
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .header(HttpHeaders.ACCEPT, "audio/mpeg")
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                .build();

        try {
            HttpResponse<InputStream> response =
                    httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
            int status = response.statusCode();
            if (status < 200 || status >= 300) {
                try (InputStream body = response.body()) {
                    body.close();
                } catch (IOException ignored) {
                    // best effort close
                }
                log.warn("ElevenLabs TTS trả về HTTP {}", status);
                throw new ServiceUnavailableException("TTS_UNAVAILABLE",
                        "Giọng đọc tạm thời không khả dụng. Vui lòng thử lại sau.");
            }
            return response.body();
        } catch (ServiceUnavailableException ex) {
            throw ex;
        } catch (IOException ex) {
            log.warn("ElevenLabs TTS connection error: {}", ex.getMessage());
            throw new ServiceUnavailableException("TTS_UNAVAILABLE",
                    "Giọng đọc tạm thời không khả dụng. Vui lòng thử lại sau.");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.warn("ElevenLabs TTS bị gián đoạn");
            throw new ServiceUnavailableException("TTS_UNAVAILABLE",
                    "Giọng đọc tạm thời không khả dụng. Vui lòng thử lại sau.");
        }
    }
}
