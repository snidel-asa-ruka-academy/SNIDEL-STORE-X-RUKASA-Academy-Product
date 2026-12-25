package com.snidel.store.voice.util;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SentenceChunkerTest {

    @Test
    void splitsNormalPunctuation() {
        SentenceChunker chunker = new SentenceChunker();
        List<String> out = new ArrayList<>();
        out.addAll(chunker.append("Chiếc áo tweed này rất hợp với bạn. Bạn thử size M nhé! "));
        out.addAll(chunker.append("Màu greige còn hàng không? "));
        assertThat(out).containsExactly(
                "Chiếc áo tweed này rất hợp với bạn.",
                "Bạn thử size M nhé!",
                "Màu greige còn hàng không?");
    }

    @Test
    void neverSplitsVietnamesePricesOrDecimals() {
        SentenceChunker chunker = new SentenceChunker();
        List<String> out = new ArrayList<>(chunker.append(
                "Áo tweed có giá 2.000.000₫ và đang giảm còn 1.5 lần so với giá gốc. "));
        assertThat(out).containsExactly(
                "Áo tweed có giá 2.000.000₫ và đang giảm còn 1.5 lần so với giá gốc.");
    }

    @Test
    void buffersShortPrefixUntilMinimumLength() {
        SentenceChunker chunker = new SentenceChunker();
        assertThat(chunker.append("Vâng. ")).isEmpty();
        List<String> out = new ArrayList<>(chunker.append(
                "Mình gợi ý chiếc cardigan len màu kem này nhé. "));
        assertThat(out).hasSize(1);
        assertThat(out.get(0)).endsWith("này nhé.");
        assertThat(out.get(0)).contains("Vâng.");
    }

    @Test
    void forceSplitsRunawaySentenceAround180Chars() {
        SentenceChunker chunker = new SentenceChunker();
        String longText = "từ ".repeat(120);
        List<String> out = new ArrayList<>(chunker.append(longText));
        assertThat(out).isNotEmpty();
        assertThat(out.get(0).length()).isLessThanOrEqualTo(SentenceChunker.MAX_SENTENCE_CHARS);
        for (String s : out) {
            assertThat(s.length()).isLessThanOrEqualTo(SentenceChunker.MAX_SENTENCE_CHARS);
        }
    }

    @Test
    void flushReturnsTrailingTextOrNullWhenBlank() {
        SentenceChunker chunker = new SentenceChunker();
        assertThat(chunker.append("Một đoạn chưa kết thúc")).isEmpty();
        assertThat(chunker.flush()).isEqualTo("Một đoạn chưa kết thúc");
        assertThat(chunker.flush()).isNull();

        SentenceChunker blank = new SentenceChunker();
        assertThat(blank.append("   ")).isEmpty();
        assertThat(blank.flush()).isNull();
    }

    @Test
    void splitsOnNewlineAndSemicolon() {
        SentenceChunker chunker = new SentenceChunker();
        List<String> out = new ArrayList<>(chunker.append(
                "Gợi ý set đồ cho bạn nhé\nÁo tweed phối chân váy dài; thêm boot cổ thấp nữa. "));
        assertThat(out).containsExactly(
                "Gợi ý set đồ cho bạn nhé",
                "Áo tweed phối chân váy dài;",
                "thêm boot cổ thấp nữa.");
    }
}
