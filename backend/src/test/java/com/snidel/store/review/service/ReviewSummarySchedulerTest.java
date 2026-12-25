package com.snidel.store.review.service;

import com.snidel.store.voice.client.GeminiLlmClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.sql.ResultSet;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReviewSummarySchedulerTest {

    private static final Instant NOW = Instant.parse("2026-12-26T20:30:00Z");

    @Mock
    private JdbcClient jdbcClient;
    @Mock
    private GeminiLlmClient geminiLlmClient;

    private ReviewSummaryScheduler scheduler() {
        return new ReviewSummaryScheduler(jdbcClient, geminiLlmClient, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static ResultSet productRow(long id, String name, int reviewCount) throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getLong("id")).thenReturn(id);
        when(rs.getString("name")).thenReturn(name);
        when(rs.getInt("review_count")).thenReturn(reviewCount);
        return rs;
    }

    private static ResultSet reviewRow(int rating, String fit, String size, String comment) throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getInt("rating")).thenReturn(rating);
        when(rs.getString("fit_feedback")).thenReturn(fit);
        when(rs.getString("purchased_size")).thenReturn(size);
        when(rs.getString("comment")).thenReturn(comment);
        return rs;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static JdbcClient.StatementSpec listSpec(List<ResultSet> rows) {
        JdbcClient.StatementSpec spec = mock(JdbcClient.StatementSpec.class);
        lenient().when(spec.param(anyString(), any())).thenReturn(spec);
        JdbcClient.MappedQuerySpec<Object> mapped = mock(JdbcClient.MappedQuerySpec.class);
        ArgumentCaptor<RowMapper> mapperCaptor = ArgumentCaptor.forClass(RowMapper.class);
        when(spec.query(mapperCaptor.capture())).thenReturn(mapped);
        when(mapped.list()).thenAnswer(inv -> {
            RowMapper<Object> mapper = (RowMapper<Object>) mapperCaptor.getValue();
            List<Object> result = new ArrayList<>();
            int index = 0;
            for (ResultSet rs : rows) {
                result.add(mapper.mapRow(rs, index++));
            }
            return result;
        });
        return spec;
    }

    private static JdbcClient.StatementSpec updateSpec(int updatedRows) {
        JdbcClient.StatementSpec spec = mock(JdbcClient.StatementSpec.class);
        lenient().when(spec.param(anyString(), any())).thenReturn(spec);
        when(spec.update()).thenReturn(updatedRows);
        return spec;
    }

    @Test
    void summarizeEligibleProducts_skipsWhenGeminiNotConfigured() {
        when(geminiLlmClient.isConfigured()).thenReturn(false);

        int result = scheduler().summarizeEligibleProducts(5);

        assertThat(result).isZero();
        verify(jdbcClient, never()).sql(anyString());
        verify(geminiLlmClient, never()).summarizeReviews(any(), any());
    }

    @Test
    void summarizeEligibleProducts_skipsWhenNoEligibleProducts() {
        when(geminiLlmClient.isConfigured()).thenReturn(true);
        JdbcClient.StatementSpec eligibleSpec = listSpec(List.of());
        when(jdbcClient.sql(anyString())).thenReturn(eligibleSpec);

        int result = scheduler().summarizeEligibleProducts(5);

        assertThat(result).isZero();
        verify(geminiLlmClient, never()).summarizeReviews(any(), any());
        verify(eligibleSpec, never()).update();
    }

    @Test
    @SuppressWarnings("unchecked")
    void summarizeEligibleProducts_upsertsSummaryWhenEligible() throws Exception {
        when(geminiLlmClient.isConfigured()).thenReturn(true);
        JdbcClient.StatementSpec eligibleSpec = listSpec(List.of(productRow(7L, "Váy hoa nhí", 4)));
        JdbcClient.StatementSpec reviewSpec = listSpec(List.of(
                reviewRow(5, "TRUE_TO_SIZE", "M", "Vải đẹp, form chuẩn"),
                reviewRow(4, "RUNS_SMALL", "M", "Hơi chật một chút"),
                reviewRow(5, "TRUE_TO_SIZE", "S", "Màu y hình")));
        JdbcClient.StatementSpec upsertSpec = updateSpec(1);
        when(jdbcClient.sql(anyString())).thenAnswer(inv -> {
            String sql = inv.getArgument(0);
            if (sql.contains("FROM products p")) {
                return eligibleSpec;
            }
            if (sql.contains("FROM product_reviews")) {
                return reviewSpec;
            }
            if (sql.contains("INSERT INTO product_review_summaries")) {
                return upsertSpec;
            }
            throw new AssertionError("Unexpected SQL: " + sql);
        });
        GeminiLlmClient.ReviewSummaryResult summary = new GeminiLlmClient.ReviewSummaryResult(
                "Vải đẹp, màu chuẩn", "Hơi chật", "Form đúng size", "gemini-3.5-flash-lite");
        when(geminiLlmClient.summarizeReviews(eq("Váy hoa nhí"), any())).thenReturn(Optional.of(summary));

        int result = scheduler().summarizeEligibleProducts(5);

        assertThat(result).isEqualTo(1);
        ArgumentCaptor<List<String>> linesCaptor = ArgumentCaptor.forClass(List.class);
        verify(geminiLlmClient).summarizeReviews(eq("Váy hoa nhí"), linesCaptor.capture());
        assertThat(linesCaptor.getValue()).hasSize(3);
        assertThat(linesCaptor.getValue().get(0))
                .contains("5/5").contains("TRUE_TO_SIZE").contains("Vải đẹp");
        verify(upsertSpec).param("pid", 7L);
        verify(upsertSpec).param("count", 4);
        verify(upsertSpec).param("pros", "Vải đẹp, màu chuẩn");
        verify(upsertSpec).param("caution", "Hơi chật");
        verify(upsertSpec).param("fit", "Form đúng size");
        verify(upsertSpec).param("model", "gemini-3.5-flash-lite");
        verify(upsertSpec).param("now", NOW);
        verify(upsertSpec).update();
    }

    @Test
    void summarizeEligibleProducts_continuesBatchOnSingleProductException() throws Exception {
        when(geminiLlmClient.isConfigured()).thenReturn(true);
        JdbcClient.StatementSpec eligibleSpec = listSpec(List.of(
                productRow(1L, "Sản phẩm lỗi", 3),
                productRow(2L, "Sản phẩm ok", 3)));
        JdbcClient.StatementSpec reviewSpec = listSpec(List.of(
                reviewRow(5, "TRUE_TO_SIZE", "M", "Ổn")));
        JdbcClient.StatementSpec upsertSpec = updateSpec(1);
        when(jdbcClient.sql(anyString())).thenAnswer(inv -> {
            String sql = inv.getArgument(0);
            if (sql.contains("FROM products p")) {
                return eligibleSpec;
            }
            if (sql.contains("FROM product_reviews")) {
                return reviewSpec;
            }
            if (sql.contains("INSERT INTO product_review_summaries")) {
                return upsertSpec;
            }
            throw new AssertionError("Unexpected SQL: " + sql);
        });
        when(geminiLlmClient.summarizeReviews(eq("Sản phẩm lỗi"), any()))
                .thenThrow(new RuntimeException("Gemini timeout"));
        when(geminiLlmClient.summarizeReviews(eq("Sản phẩm ok"), any()))
                .thenReturn(Optional.of(new GeminiLlmClient.ReviewSummaryResult(
                        "Tốt", "", "Đúng size", "gemini-3.5-flash-lite")));

        int result = scheduler().summarizeEligibleProducts(5);

        assertThat(result).isEqualTo(1);
        verify(geminiLlmClient).summarizeReviews(eq("Sản phẩm ok"), any());
        verify(upsertSpec).param("pid", 2L);
        verify(upsertSpec).update();
    }
}
