package com.snidel.store.retention;

import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.notification.channel.NotificationChannelFactory;
import com.snidel.store.notification.domain.NotificationType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

/**
 * F06 — Abandoned Cart Recovery (2h/24h) & Marketing Opt-in Preferences.
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/users/me/preferences")
@RequiredArgsConstructor
public class RetentionController {

    private final JdbcClient jdbcClient;
    private final IdentityApi identityApi;
    private final NotificationChannelFactory notificationChannelFactory;
    private final Clock clock;

    @GetMapping
    public Map<String, Object> getPreferences(@AuthenticationPrincipal Jwt jwt) {
        AuthenticatedUser user = identityApi.requireActiveUser(jwt.getSubject());
        Boolean optIn = jdbcClient.sql("SELECT marketing_opt_in FROM users WHERE id = :id")
                .param("id", user.id()).query(Boolean.class).optional().orElse(true);
        return Map.of("marketingOptIn", Boolean.TRUE.equals(optIn));
    }

    @PatchMapping
    @Transactional
    public Map<String, Object> updatePreferences(
            @AuthenticationPrincipal Jwt jwt,
            @RequestBody Map<String, Boolean> body
    ) {
        AuthenticatedUser user = identityApi.requireActiveUser(jwt.getSubject());
        boolean optIn = body == null || body.get("marketingOptIn") == null || Boolean.TRUE.equals(body.get("marketingOptIn"));
        jdbcClient.sql("UPDATE users SET marketing_opt_in = :optIn WHERE id = :id")
                .param("optIn", optIn).param("id", user.id()).update();
        return Map.of("marketingOptIn", optIn);
    }

    @Scheduled(fixedDelayString = "${app.scheduler.cart-recovery-ms:900000}")
    @Transactional
    public void scanAbandonedCarts() {
        Instant now = Instant.now(clock);
        Instant twoHoursAgo = now.minus(2, ChronoUnit.HOURS);
        Instant fortyEightHoursAgo = now.minus(48, ChronoUnit.HOURS);
        List<AbandonedCartRow> rows = jdbcClient.sql("""
                SELECT c.id AS cart_id, c.user_id, u.email, GREATEST(c.updated_at, MAX(ci.updated_at)) AS last_activity
                FROM carts c
                JOIN cart_items ci ON ci.cart_id = c.id
                JOIN users u ON u.id = c.user_id AND u.status = 'ACTIVE' AND u.marketing_opt_in = 1
                GROUP BY c.id, c.user_id, u.email, c.updated_at
                HAVING last_activity <= :twoHoursAgo AND last_activity >= :fortyEightHoursAgo
                """)
                .param("twoHoursAgo", twoHoursAgo)
                .param("fortyEightHoursAgo", fortyEightHoursAgo)
                .query((rs, row) -> new AbandonedCartRow(
                        rs.getLong("cart_id"), rs.getLong("user_id"),
                        rs.getString("email"), rs.getTimestamp("last_activity").toInstant()
                )).list();

        for (AbandonedCartRow row : rows) {
            String stage = row.lastActivity().isBefore(now.minus(24, ChronoUnit.HOURS)) ? "REMINDER_24H" : "REMINDER_2H";
            int inserted = jdbcClient.sql("""
                    INSERT IGNORE INTO cart_recovery_logs (cart_id, user_id, stage, cart_updated_at_snapshot)
                    VALUES (:cartId, :userId, :stage, :snap)
                    """)
                    .param("cartId", row.cartId()).param("userId", row.userId())
                    .param("stage", stage).param("snap", row.lastActivity()).update();
            if (inserted > 0) {
                notificationChannelFactory.dispatchAll(
                        row.userId(), row.email(), NotificationType.ORDER_PLACED,
                        "Giỏ hàng SNIDEL vẫn đang đợi bạn",
                        "Thiết kế bạn chọn vẫn còn trong giỏ hàng — hoàn tất đơn sớm để tránh hết size nhé.",
                        "CART-" + row.cartId()
                );
            }
        }
    }

    private record AbandonedCartRow(Long cartId, Long userId, String email, Instant lastActivity) {}
}
