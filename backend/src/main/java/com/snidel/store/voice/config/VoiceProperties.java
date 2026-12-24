package com.snidel.store.voice.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

@ConfigurationProperties(prefix = "app.voice")
public record VoiceProperties(
        boolean enabled,
        Stt stt,
        Llm llm,
        Tts tts
) {

    public VoiceProperties {
        if (stt == null) {
            stt = new Stt("", "", "", "");
        }
        if (llm == null) {
            llm = new Llm("", "", "");
        }
        if (tts == null) {
            tts = new Tts("", "", "");
        }
    }

    public boolean sttConfigured() {
        return hasKey(stt.deepgramApiKey())
                || (hasKey(stt.cloudflareAccountId()) && hasKey(stt.cloudflareApiToken()));
    }

    public boolean llmConfigured() {
        return hasKey(llm.geminiApiKey());
    }

    public boolean ttsConfigured() {
        return hasKey(tts.elevenLabsApiKey());
    }

    static boolean hasKey(String value) {
        return value != null && !value.isBlank();
    }

    static String nullToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    static String orDefault(String value, String fallback) {
        String trimmed = nullToEmpty(value);
        return trimmed.isEmpty() ? fallback : trimmed;
    }

    public record Stt(
            String deepgramApiKey,
            String cloudflareAccountId,
            String cloudflareApiToken,
            String deepgramUrl,
            String cloudflareBaseUrl
    ) {
        @ConstructorBinding
        public Stt {
            deepgramApiKey = nullToEmpty(deepgramApiKey);
            cloudflareAccountId = nullToEmpty(cloudflareAccountId);
            cloudflareApiToken = nullToEmpty(cloudflareApiToken);
            deepgramUrl = orDefault(deepgramUrl, "https://api.deepgram.com/v1/listen");
            cloudflareBaseUrl = orDefault(cloudflareBaseUrl, "https://api.cloudflare.com/client/v4");
        }

        public Stt(
                String deepgramApiKey,
                String cloudflareAccountId,
                String cloudflareApiToken,
                String deepgramUrl
        ) {
            this(deepgramApiKey, cloudflareAccountId, cloudflareApiToken, deepgramUrl,
                    "https://api.cloudflare.com/client/v4");
        }

        public Stt(String deepgramApiKey, String cloudflareAccountId, String cloudflareApiToken) {
            this(deepgramApiKey, cloudflareAccountId, cloudflareApiToken,
                    "https://api.deepgram.com/v1/listen", "https://api.cloudflare.com/client/v4");
        }

        public boolean deepgramConfigured() {
            return hasKey(deepgramApiKey);
        }

        public boolean cloudflareConfigured() {
            return hasKey(cloudflareAccountId) && hasKey(cloudflareApiToken);
        }
    }

    public record Llm(
            String geminiApiKey,
            String model,
            String baseUrl
    ) {
        @ConstructorBinding
        public Llm {
            geminiApiKey = nullToEmpty(geminiApiKey);
            model = orDefault(model, "gemini-3.5-flash-lite");
            baseUrl = orDefault(baseUrl, "https://generativelanguage.googleapis.com/v1beta");
        }

        public Llm(String geminiApiKey, String model) {
            this(geminiApiKey, model, "https://generativelanguage.googleapis.com/v1beta");
        }
    }

    public record Tts(
            String elevenLabsApiKey,
            String voiceId,
            String modelId,
            String baseUrl
    ) {
        @ConstructorBinding
        public Tts {
            elevenLabsApiKey = nullToEmpty(elevenLabsApiKey);
            voiceId = orDefault(voiceId, "EXAVITQu4vr4xnSDxMaL");
            modelId = orDefault(modelId, "eleven_flash_v2_5");
            baseUrl = orDefault(baseUrl, "https://api.elevenlabs.io/v1");
        }

        public Tts(String elevenLabsApiKey, String voiceId, String modelId) {
            this(elevenLabsApiKey, voiceId, modelId, "https://api.elevenlabs.io/v1");
        }

        public Tts(String elevenLabsApiKey) {
            this(elevenLabsApiKey, "EXAVITQu4vr4xnSDxMaL", "eleven_flash_v2_5",
                    "https://api.elevenlabs.io/v1");
        }
    }
}
