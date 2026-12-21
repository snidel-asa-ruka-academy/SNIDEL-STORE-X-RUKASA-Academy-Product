package com.snidel.store.voice.dto;

public record VoiceStatusResponse(
        boolean enabled,
        boolean sttConfigured,
        boolean llmConfigured,
        boolean ttsConfigured,
        Providers providers
) {

    public record Providers(
            String sttPrimary,
            String sttFallback,
            String llm,
            String tts
    ) {
    }
}
