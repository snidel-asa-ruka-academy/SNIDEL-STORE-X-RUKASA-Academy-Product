package com.snidel.store.voice.service;

import com.snidel.store.voice.client.ElevenLabsTtsClient;
import com.snidel.store.voice.client.GeminiLlmClient;
import com.snidel.store.voice.client.SttFallbackOrchestrator;
import com.snidel.store.voice.dto.VoiceHistoryMessage;
import com.snidel.store.voice.util.TtsTextSanitizer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.util.List;

@Service
@RequiredArgsConstructor
public class VoiceStylistService {

    private final SttFallbackOrchestrator sttOrchestrator;
    private final GeminiLlmClient llmClient;
    private final ElevenLabsTtsClient ttsClient;

    public VoiceTurnResult processAudio(byte[] audioBytes, String contentType,
                                        List<VoiceHistoryMessage> history, String editionCode) {
        SttFallbackOrchestrator.SttResult stt = sttOrchestrator.transcribe(audioBytes, contentType);
        String reply = llmClient.chat(stt.text(), history, editionCode);
        String sanitizedReply = TtsTextSanitizer.sanitizeForTts(reply);
        StreamingResponseBody body = ttsClient.synthesize(sanitizedReply);
        return new VoiceTurnResult(stt.text(), sanitizedReply, stt.provider(), body);
    }

    public VoiceTurnResult processText(String userText, List<VoiceHistoryMessage> history, String editionCode) {
        String reply = llmClient.chat(userText, history, editionCode);
        String sanitizedReply = TtsTextSanitizer.sanitizeForTts(reply);
        StreamingResponseBody body = ttsClient.synthesize(sanitizedReply);
        return new VoiceTurnResult(userText, sanitizedReply, null, body);
    }

    public record VoiceTurnResult(
            String userText,
            String replyText,
            String sttProvider,
            StreamingResponseBody body
    ) {
    }
}
