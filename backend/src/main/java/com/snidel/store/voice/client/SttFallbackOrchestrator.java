package com.snidel.store.voice.client;

import com.snidel.store.shared.exception.ServiceUnavailableException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class SttFallbackOrchestrator {

    private final DeepgramSttClient deepgramClient;
    private final CloudflareWhisperSttClient cloudflareClient;

    public SttFallbackOrchestrator(DeepgramSttClient deepgramClient,
                                   CloudflareWhisperSttClient cloudflareClient) {
        this.deepgramClient = deepgramClient;
        this.cloudflareClient = cloudflareClient;
    }

    public SttResult transcribe(byte[] audioBytes, String contentType) {
        if (!deepgramClient.isConfigured() && !cloudflareClient.isConfigured()) {
            throw new ServiceUnavailableException("VOICE_NOT_CONFIGURED",
                    "Dịch vụ nhận diện giọng nói chưa được cấu hình. Vui lòng dán API key STT vào backend.");
        }

        ServiceUnavailableException lastError = null;

        if (deepgramClient.isConfigured()) {
            try {
                String text = deepgramClient.transcribe(audioBytes, contentType);
                return new SttResult(text, deepgramClient.providerName());
            } catch (ServiceUnavailableException ex) {
                lastError = ex;
                log.warn("Deepgram STT unavailable ({}), trying Cloudflare fallback", ex.getCode());
            }
        }

        if (cloudflareClient.isConfigured()) {
            try {
                String text = cloudflareClient.transcribe(audioBytes, contentType);
                return new SttResult(text, cloudflareClient.providerName());
            } catch (ServiceUnavailableException ex) {
                lastError = ex;
                log.warn("Cloudflare STT unavailable ({})", ex.getCode());
            }
        }

        if (lastError != null) {
            throw lastError;
        }
        throw new ServiceUnavailableException("STT_UNAVAILABLE",
                "Nhận diện giọng nói tạm thời không khả dụng. Vui lòng thử lại sau.");
    }

    public record SttResult(String text, String provider) {
    }
}
