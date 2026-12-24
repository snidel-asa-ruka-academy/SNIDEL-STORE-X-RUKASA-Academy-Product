package com.snidel.store.voice.dto;

import java.util.LinkedHashSet;
import java.util.List;

public record VoiceChatRequest(
        String text,
        List<VoiceHistoryMessage> history,
        String editionCode,
        List<String> recentSlugs
) {
    static final int MAX_RECENT_SLUGS = 6;

    public VoiceChatRequest {
        recentSlugs = sanitizeSlugs(recentSlugs);
    }

    public VoiceChatRequest(String text, List<VoiceHistoryMessage> history, String editionCode) {
        this(text, history, editionCode, List.of());
    }

    public static List<String> sanitizeSlugs(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        LinkedHashSet<String> slugs = new LinkedHashSet<>();
        for (String value : raw) {
            if (value == null) {
                continue;
            }
            String trimmed = value.trim();
            if (trimmed.isEmpty() || trimmed.length() > 120 || !trimmed.matches("[A-Za-z0-9_-]+")) {
                continue;
            }
            slugs.add(trimmed);
            if (slugs.size() >= MAX_RECENT_SLUGS) {
                break;
            }
        }
        return List.copyOf(slugs);
    }
}
