package com.snidel.store.voice.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TtsTextSanitizerTest {

    @Test
    void stripsMarkdownAndInlineFormatting() {
        String input = "**Áo tweed** này *rất đẹp* và `dễ phối` đồ_cùng_snidel #collection";
        String result = TtsTextSanitizer.sanitizeForTts(input);
        assertThat(result).doesNotContain("*").doesNotContain("#").doesNotContain("`").doesNotContain("_");
        assertThat(result).contains("Áo tweed");
        assertThat(result).contains("rất đẹp");
    }

    @Test
    void keepsLinkTextAndRemovesUrls() {
        String input = "Mời bạn xem [Áo khoác 1023](https://snidel.example/p/1023) và https://example.com/sale ngay nhé.";
        String result = TtsTextSanitizer.sanitizeForTts(input);
        assertThat(result).contains("Áo khoác 1023");
        assertThat(result).doesNotContain("https://");
        assertThat(result).doesNotContain("http://");
        assertThat(result).doesNotContain("example.com");
    }

    @Test
    void removesLeadingBulletsAndHeadings() {
        String input = "- Áo đầu tiên\n* Áo thứ hai\n• Áo thứ ba\n1. Áo thứ tư\n## Tiêu đề";
        String result = TtsTextSanitizer.sanitizeForTts(input);
        assertThat(result).doesNotStartWith("-").doesNotStartWith("*").doesNotStartWith("•");
        assertThat(result).doesNotContain("##");
        assertThat(result).contains("Áo đầu tiên").contains("Áo thứ hai").contains("Áo thứ ba").contains("Áo thứ tư");
    }

    @Test
    void removesEmojiAndNonBmpCharacters() {
        String input = "Áo này màu greige rất xinh 😍✨👗 nhé";
        String result = TtsTextSanitizer.sanitizeForTts(input);
        assertThat(result).contains("greige").contains("xinh");
        assertThat(result.codePoints().allMatch(cp -> cp <= 0xFFFF)).isTrue();
    }

    @Test
    void collapsesWhitespace() {
        String input = "  Áo   tweed\n\n  màu   ivory   rất đẹp  ";
        String result = TtsTextSanitizer.sanitizeForTts(input);
        assertThat(result).isEqualTo("Áo tweed màu ivory rất đẹp");
    }

    @Test
    void truncatesAtSentenceBoundaryWithinLimit() {
        String sentence = "Áo tweed màu greige này đang rất được yêu thích tại cửa hàng. ";
        String input = sentence.repeat(10);
        String result = TtsTextSanitizer.sanitizeForTts(input);
        assertThat(result.length()).isLessThanOrEqualTo(TtsTextSanitizer.MAX_TTS_CHARS);
        assertThat(result).endsWith(".");
    }

    @Test
    void truncatesAtWordBoundaryWithinLimit() {
        String input = "Áo khoác tweed ".repeat(60);
        String result = TtsTextSanitizer.sanitizeForTts(input);
        assertThat(result.length()).isLessThanOrEqualTo(TtsTextSanitizer.MAX_TTS_CHARS);
        assertThat(result).doesNotEndWith("Áo");
        assertThat(result).isNotBlank();
    }

    @Test
    void blankOrNullReturnsEmpty() {
        assertThat(TtsTextSanitizer.sanitizeForTts(null)).isEmpty();
        assertThat(TtsTextSanitizer.sanitizeForTts("   ")).isEmpty();
    }
}
