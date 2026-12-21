package com.snidel.store.voice.dto;

import java.util.List;

public record VoiceChatRequest(
        String text,
        List<VoiceHistoryMessage> history,
        String editionCode
) {
}
