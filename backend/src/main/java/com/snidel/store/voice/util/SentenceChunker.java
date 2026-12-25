package com.snidel.store.voice.util;

import java.util.ArrayList;
import java.util.List;

public final class SentenceChunker {

    public static final int MIN_SENTENCE_CHARS = 18;
    public static final int MAX_SENTENCE_CHARS = 180;

    private final StringBuilder buffer = new StringBuilder();

    public List<String> append(String delta) {
        if (delta != null && !delta.isEmpty()) {
            buffer.append(delta);
        }
        List<String> sentences = new ArrayList<>();
        while (true) {
            int boundary = findBoundary();
            if (boundary >= 0 && boundary < MAX_SENTENCE_CHARS) {
                emit(sentences, boundary + 1);
                continue;
            }
            if (buffer.length() >= MAX_SENTENCE_CHARS) {
                emit(sentences, forceSplitIndex());
                continue;
            }
            return sentences;
        }
    }

    public String flush() {
        String rest = buffer.toString().trim();
        buffer.setLength(0);
        return rest.isEmpty() ? null : rest;
    }

    private int findBoundary() {
        int len = buffer.length();
        for (int i = 0; i < len; i++) {
            char c = buffer.charAt(i);
            boolean terminator = switch (c) {
                case '!', '?', ';', '\n' -> true;
                case '.' -> !(i > 0 && i + 1 < len
                        && Character.isDigit(buffer.charAt(i - 1))
                        && Character.isDigit(buffer.charAt(i + 1)));
                default -> false;
            };
            if (!terminator) {
                continue;
            }
            if (c != '\n') {
                if (i + 1 >= len) {
                    return -1;
                }
                if (!Character.isWhitespace(buffer.charAt(i + 1))) {
                    continue;
                }
            }
            String candidate = buffer.substring(0, i + 1).trim();
            if (candidate.length() >= MIN_SENTENCE_CHARS) {
                return i;
            }
        }
        return -1;
    }

    private int forceSplitIndex() {
        int limit = Math.min(MAX_SENTENCE_CHARS, buffer.length() - 1);
        for (int i = limit; i > 0; i--) {
            if (Character.isWhitespace(buffer.charAt(i))) {
                return i;
            }
        }
        int idx = MAX_SENTENCE_CHARS;
        if (idx < buffer.length() && Character.isLowSurrogate(buffer.charAt(idx))) {
            idx++;
        }
        return idx;
    }

    private void emit(List<String> out, int endExclusive) {
        int end = Math.min(endExclusive, buffer.length());
        String chunk = buffer.substring(0, end).trim();
        buffer.delete(0, end);
        while (buffer.length() > 0 && Character.isWhitespace(buffer.charAt(0))) {
            buffer.deleteCharAt(0);
        }
        if (!chunk.isEmpty()) {
            out.add(chunk);
        }
    }
}
