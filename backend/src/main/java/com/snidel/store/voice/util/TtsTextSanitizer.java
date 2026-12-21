package com.snidel.store.voice.util;

import java.util.regex.Pattern;

public final class TtsTextSanitizer {

    public static final int MAX_TTS_CHARS = 420;

    private static final Pattern MARKDOWN_LINK = Pattern.compile("\\[([^\\]]+)\\]\\([^)]*\\)");
    private static final Pattern IMAGE = Pattern.compile("!\\[([^\\]]*)\\]\\([^)]*\\)");
    private static final Pattern URL = Pattern.compile("https?://\\S+");
    private static final Pattern BULLET_LINE = Pattern.compile(
            "(?m)^\\s*(?:[-*•]\\s+|\\d+[.)]\\s+|\\d+\\.\\s+|#{1,6}\\s+|>>?\\s*)");
    private static final Pattern HTML_TAG = Pattern.compile("<[^>]+>");
    private static final Pattern MARKDOWN_CHARS = Pattern.compile("[*_`~#>]");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private TtsTextSanitizer() {
    }

    public static String sanitizeForTts(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String text = raw;
        text = IMAGE.matcher(text).replaceAll("$1");
        text = MARKDOWN_LINK.matcher(text).replaceAll("$1");
        text = URL.matcher(text).replaceAll(" ");
        text = HTML_TAG.matcher(text).replaceAll(" ");
        text = BULLET_LINE.matcher(text).replaceAll("");
        text = MARKDOWN_CHARS.matcher(text).replaceAll("");
        text = stripNonBmp(text);
        text = WHITESPACE.matcher(text).replaceAll(" ").trim();
        return truncate(text, MAX_TTS_CHARS);
    }

    static String truncate(String text, int maxChars) {
        if (text == null || text.length() <= maxChars) {
            return text == null ? "" : text;
        }
        String cut = text.substring(0, maxChars);
        int lastSentenceEnd = Math.max(
                cut.lastIndexOf(". "), cut.lastIndexOf("! "));
        int lastQuestion = cut.lastIndexOf("? ");
        lastSentenceEnd = Math.max(lastSentenceEnd, lastQuestion);
        if (lastSentenceEnd >= maxChars * 0.5) {
            return cut.substring(0, lastSentenceEnd + 1).trim();
        }
        int lastSpace = cut.lastIndexOf(' ');
        if (lastSpace >= maxChars * 0.5) {
            return cut.substring(0, lastSpace).trim();
        }
        return cut.trim();
    }

    private static String stripNonBmp(String text) {
        StringBuilder builder = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); ) {
            int codePoint = text.codePointAt(i);
            if (codePoint > 0xFFFF) {
                i += Character.charCount(codePoint);
                continue;
            }
            int type = Character.getType(codePoint);
            if (type == Character.SURROGATE || type == Character.OTHER_SYMBOL
                    || type == Character.MODIFIER_SYMBOL
                    || type == Character.MATH_SYMBOL
                    || type == Character.CURRENCY_SYMBOL) {
                i += Character.charCount(codePoint);
                continue;
            }
            builder.appendCodePoint(codePoint);
            i += Character.charCount(codePoint);
        }
        return builder.toString();
    }
}
