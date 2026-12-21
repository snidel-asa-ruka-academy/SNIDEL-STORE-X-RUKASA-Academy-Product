package com.snidel.store.voice.client;

import com.snidel.store.shared.exception.ServiceUnavailableException;
import com.snidel.store.voice.config.VoiceProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VoiceSttFallbackTest {

    @Mock
    private DeepgramSttClient deepgram;

    @Mock
    private CloudflareWhisperSttClient cloudflare;

    private SttFallbackOrchestrator orchestrator() {
        return new SttFallbackOrchestrator(deepgram, cloudflare);
    }

    @Test
    void deepgramSuccess_returnsDeepgramWithoutFallback() {
        when(deepgram.isConfigured()).thenReturn(true);
        when(deepgram.providerName()).thenReturn("deepgram");
        when(deepgram.transcribe(new byte[]{1, 2, 3}, "audio/webm")).thenReturn("Áo tweed màu greige");

        SttFallbackOrchestrator.SttResult result =
                orchestrator().transcribe(new byte[]{1, 2, 3}, "audio/webm");

        assertThat(result.text()).isEqualTo("Áo tweed màu greige");
        assertThat(result.provider()).isEqualTo("deepgram");
        verify(cloudflare, never()).transcribe(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void deepgramUnavailable_fallsBackToCloudflare() {
        when(deepgram.isConfigured()).thenReturn(true);
        when(cloudflare.isConfigured()).thenReturn(true);
        when(deepgram.transcribe(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString()))
                .thenThrow(new ServiceUnavailableException("STT_UNAVAILABLE", "Deepgram 429"));
        when(cloudflare.providerName()).thenReturn("cloudflare");
        when(cloudflare.transcribe(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString()))
                .thenReturn("Áo satin màu ivory");

        SttFallbackOrchestrator.SttResult result =
                orchestrator().transcribe(new byte[]{9}, "audio/webm");

        assertThat(result.text()).isEqualTo("Áo satin màu ivory");
        assertThat(result.provider()).isEqualTo("cloudflare");
    }

    @Test
    void bothUnconfigured_throws503VoiceNotConfigured() {
        when(deepgram.isConfigured()).thenReturn(false);
        when(cloudflare.isConfigured()).thenReturn(false);

        assertThatThrownBy(() -> orchestrator().transcribe(new byte[]{1}, "audio/webm"))
                .isInstanceOfSatisfying(ServiceUnavailableException.class, ex -> {
                    assertThat(ex.getCode()).isEqualTo("VOICE_NOT_CONFIGURED");
                    assertThat(ex.getStatus().value()).isEqualTo(503);
                });
    }

    @Test
    void emptyVoiceProperties_reportUnconfigured() {
        VoiceProperties loop = new VoiceProperties(true, null, new VoiceProperties.Llm("", ""),
                new VoiceProperties.Tts(""));
        assertThat(loop.sttConfigured()).isFalse();
        assertThat(loop.llmConfigured()).isFalse();
        assertThat(loop.ttsConfigured()).isFalse();
        assertThat(loop.stt().deepgramApiKey()).isEmpty();
        assertThat(loop.stt().cloudflareApiToken()).isEmpty();
        assertThat(loop.llm().geminiApiKey()).isEmpty();
        assertThat(loop.tts().elevenLabsApiKey()).isEmpty();
    }
}
