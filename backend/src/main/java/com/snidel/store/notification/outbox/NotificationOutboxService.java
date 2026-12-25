package com.snidel.store.notification.outbox;

import com.snidel.store.shared.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * DB-backed transactional notification outbox with exponential-backoff retry.
 * Works cleanly with zero external broker (Kafka/RabbitMQ/Redis) and degrades gracefully
 * when SMTP is not configured.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationOutboxService {

    private static final int DEFAULT_MAX_ATTEMPTS = 5;
    private static final long BASE_RETRY_SECONDS = 300L; // 5 minutes

    private final JdbcClient jdbcClient;
    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final Clock clock;
    @Value("${spring.mail.host:}")
    private String mailHost = "";

    @Transactional
    public void enqueue(String eventType, String recipientEmail, Long recipientUserId, String subject, String payloadJson) {
        if (eventType == null || eventType.isBlank() || subject == null || subject.isBlank()) {
            return;
        }
        String safePayload = (payloadJson == null || payloadJson.isBlank()) ? "{}" : payloadJson;
        Instant now = Instant.now(clock);
        jdbcClient.sql("""
                INSERT INTO notification_outbox
                    (event_type, recipient_email, recipient_user_id, subject, payload_json,
                     status, attempts, max_attempts, next_attempt_at, created_at, updated_at)
                VALUES (:eventType, :email, :uid, :subject, :payload, 'PENDING', 0, :maxAttempts, :now, :now, :now)
                """)
                .param("eventType", truncate(eventType.trim(), 64))
                .param("email", recipientEmail == null || recipientEmail.isBlank() ? null : truncate(recipientEmail.trim(), 255))
                .param("uid", recipientUserId)
                .param("subject", truncate(subject.trim(), 255))
                .param("payload", safePayload)
                .param("maxAttempts", DEFAULT_MAX_ATTEMPTS)
                .param("now", now)
                .update();
    }

    public int processPending(int maxBatch) {
        if (maxBatch <= 0) {
            return 0;
        }
        Instant now = Instant.now(clock);
        List<OutboxRow> due = jdbcClient.sql("""
                SELECT id, event_type, recipient_email, subject, payload_json, attempts, max_attempts
                FROM notification_outbox
                WHERE status = 'PENDING' AND next_attempt_at <= :now AND attempts < max_attempts
                ORDER BY next_attempt_at ASC, id ASC
                LIMIT :limit
                """)
                .param("now", now)
                .param("limit", maxBatch)
                .query((rs, row) -> new OutboxRow(
                        rs.getLong("id"),
                        rs.getString("event_type"),
                        rs.getString("recipient_email"),
                        rs.getString("subject"),
                        rs.getString("payload_json"),
                        rs.getInt("attempts"),
                        rs.getInt("max_attempts")
                ))
                .list();

        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        int sent = 0;
        for (OutboxRow row : due) {
            int nextAttempt = row.attempts() + 1;
            try {
                if (row.recipientEmail() == null || row.recipientEmail().isBlank()) {
                    markSent(row.id(), nextAttempt, now);
                    sent++;
                    continue;
                }
                if (mailSender == null || mailHost == null || mailHost.isBlank()) {
                    scheduleRetryOrFail(row.id(), nextAttempt, row.maxAttempts(), "MAIL_NOT_CONFIGURED", now);
                    continue;
                }
                SimpleMailMessage msg = new SimpleMailMessage();
                msg.setTo(row.recipientEmail());
                msg.setSubject(row.subject());
                msg.setText(row.payloadJson());
                mailSender.send(msg);
                markSent(row.id(), nextAttempt, now);
                sent++;
            } catch (RuntimeException ex) {
                log.warn("Outbox delivery failed for id={} attempt={}: {}", row.id(), nextAttempt, ex.getMessage());
                scheduleRetryOrFail(row.id(), nextAttempt, row.maxAttempts(), truncate(ex.getMessage(), 500), now);
            }
        }
        return sent;
    }

    public List<Map<String, Object>> listRecent(String status, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 100));
        String cleanStatus = (status == null || status.isBlank()) ? null : status.trim().toUpperCase();
        String sql = cleanStatus == null
                ? """
                    SELECT id, event_type, recipient_email, recipient_user_id, subject, status,
                           attempts, max_attempts, last_error, next_attempt_at, sent_at, created_at
                    FROM notification_outbox ORDER BY id DESC LIMIT :limit
                  """
                : """
                    SELECT id, event_type, recipient_email, recipient_user_id, subject, status,
                           attempts, max_attempts, last_error, next_attempt_at, sent_at, created_at
                    FROM notification_outbox WHERE status = :status ORDER BY id DESC LIMIT :limit
                  """;
        var spec = jdbcClient.sql(sql).param("limit", safeLimit);
        if (cleanStatus != null) {
            spec = spec.param("status", cleanStatus);
        }
        return spec.query((rs, row) -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", rs.getLong("id"));
            item.put("eventType", rs.getString("event_type"));
            item.put("recipientEmail", rs.getString("recipient_email"));
            item.put("recipientUserId", rs.getObject("recipient_user_id", Long.class));
            item.put("subject", rs.getString("subject"));
            item.put("status", rs.getString("status"));
            item.put("attempts", rs.getInt("attempts"));
            item.put("maxAttempts", rs.getInt("max_attempts"));
            item.put("lastError", rs.getString("last_error"));
            var nextAt = rs.getTimestamp("next_attempt_at");
            var sentAt = rs.getTimestamp("sent_at");
            var createdAt = rs.getTimestamp("created_at");
            item.put("nextAttemptAt", nextAt == null ? null : nextAt.toInstant().toString());
            item.put("sentAt", sentAt == null ? null : sentAt.toInstant().toString());
            item.put("createdAt", createdAt == null ? null : createdAt.toInstant().toString());
            return item;
        }).list();
    }

    public Map<String, Long> statusCounts() {
        Map<String, Long> counts = new LinkedHashMap<>();
        counts.put("PENDING", 0L);
        counts.put("SENT", 0L);
        counts.put("FAILED", 0L);
        jdbcClient.sql("SELECT status, COUNT(*) AS cnt FROM notification_outbox GROUP BY status")
                .query((rs, row) -> {
                    counts.put(rs.getString("status"), rs.getLong("cnt"));
                    return null;
                }).list();
        return counts;
    }

    @Transactional
    public Map<String, Object> retryNow(Long id) {
        Instant now = Instant.now(clock);
        int updated = jdbcClient.sql("""
                UPDATE notification_outbox
                SET status = 'PENDING', attempts = 0, last_error = NULL, next_attempt_at = :now, updated_at = :now
                WHERE id = :id
                """)
                .param("id", id)
                .param("now", now)
                .update();
        if (updated == 0) {
            throw new NotFoundException("OUTBOX_NOT_FOUND", "Không tìm thấy bản ghi hàng đợi thông báo.");
        }
        return Map.of("id", id, "status", "PENDING");
    }

    private void markSent(Long id, int attempts, Instant now) {
        jdbcClient.sql("""
                UPDATE notification_outbox
                SET status = 'SENT', attempts = :attempts, last_error = NULL, sent_at = :now, updated_at = :now
                WHERE id = :id
                """)
                .param("attempts", attempts)
                .param("now", now)
                .param("id", id)
                .update();
    }

    private void scheduleRetryOrFail(Long id, int attempts, int maxAttempts, String error, Instant now) {
        boolean exhausted = attempts >= maxAttempts;
        long delaySeconds = BASE_RETRY_SECONDS * (1L << Math.min(attempts - 1, 4));
        jdbcClient.sql("""
                UPDATE notification_outbox
                SET status = :status, attempts = :attempts, last_error = :error,
                    next_attempt_at = :nextAt, updated_at = :now
                WHERE id = :id
                """)
                .param("status", exhausted ? "FAILED" : "PENDING")
                .param("attempts", attempts)
                .param("error", error == null ? "UNKNOWN_ERROR" : truncate(error, 500))
                .param("nextAt", now.plusSeconds(delaySeconds))
                .param("now", now)
                .param("id", id)
                .update();
    }

    private static String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }

    private record OutboxRow(Long id, String eventType, String recipientEmail, String subject,
                             String payloadJson, int attempts, int maxAttempts) {}
}
