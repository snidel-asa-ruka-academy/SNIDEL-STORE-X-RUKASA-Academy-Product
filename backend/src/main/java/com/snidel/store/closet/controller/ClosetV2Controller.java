package com.snidel.store.closet.controller;

import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.media.CloudinaryMediaService;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * F08 — Digital Closet v2: Cloudinary upload, Wear counter / Cost-Per-Wear & Outfit Calendar.
 */
@RestController
@RequestMapping("/api/v1/closet")
@RequiredArgsConstructor
public class ClosetV2Controller {

    private final JdbcClient jdbcClient;
    private final IdentityApi identityApi;
    private final CloudinaryMediaService cloudinaryMediaService;
    private final Clock clock;

    @PostMapping("/items/upload")
    public Map<String, String> uploadImage(@AuthenticationPrincipal Jwt jwt, @RequestParam("file") MultipartFile file) throws java.io.IOException {
        identityApi.requireActiveUser(jwt.getSubject());
        var uploaded = cloudinaryMediaService.upload(file.getBytes(), file.getContentType());
        return Map.of("url", uploaded.imageUrl());
    }

    @PostMapping("/wear")
    @Transactional
    public Map<String, Object> recordWear(@AuthenticationPrincipal Jwt jwt, @RequestBody WearRequest request) {
        AuthenticatedUser user = identityApi.requireActiveUser(jwt.getSubject());
        String source = request.itemSource() == null ? "CUSTOM" : request.itemSource().trim().toUpperCase();
        if (!"CUSTOM".equals(source) && !"PURCHASED".equals(source)) {
            throw new BadRequestException("INVALID_ITEM_SOURCE", "itemSource phải là PURCHASED hoặc CUSTOM.", "itemSource");
        }
        Instant now = Instant.now(clock);
        jdbcClient.sql("""
                INSERT INTO closet_wear_stats (user_id, item_source, item_ref_id, wear_count, last_worn_at)
                VALUES (:uid, :src, :refId, 1, :now)
                ON DUPLICATE KEY UPDATE wear_count = wear_count + 1, last_worn_at = :now
                """)
                .param("uid", user.id()).param("src", source)
                .param("refId", request.itemRefId()).param("now", now).update();

        int wearCount = jdbcClient.sql("""
                SELECT wear_count FROM closet_wear_stats
                WHERE user_id = :uid AND item_source = :src AND item_ref_id = :refId
                """).param("uid", user.id()).param("src", source).param("refId", request.itemRefId())
                .query(Integer.class).single();

        BigDecimal unitPrice = resolvePrice(user.id(), source, request.itemRefId());
        BigDecimal cpw = (unitPrice != null && wearCount > 0)
                ? unitPrice.divide(BigDecimal.valueOf(wearCount), 0, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;

        return Map.of(
                "itemSource", source,
                "itemRefId", request.itemRefId(),
                "wearCount", wearCount,
                "lastWornAt", now.toString(),
                "costPerWear", cpw
        );
    }

    @GetMapping("/wear-stats")
    public List<Map<String, Object>> listWearStats(@AuthenticationPrincipal Jwt jwt) {
        AuthenticatedUser user = identityApi.requireActiveUser(jwt.getSubject());
        List<WearStatRow> rows = jdbcClient.sql("""
                SELECT item_source, item_ref_id, wear_count, last_worn_at
                FROM closet_wear_stats
                WHERE user_id = :uid
                ORDER BY last_worn_at DESC, id DESC
                """)
                .param("uid", user.id())
                .query((rs, rowNum) -> {
                    var lastWornAt = rs.getTimestamp("last_worn_at");
                    return new WearStatRow(
                            rs.getString("item_source"),
                            rs.getLong("item_ref_id"),
                            rs.getInt("wear_count"),
                            lastWornAt == null ? null : lastWornAt.toInstant()
                    );
                })
                .list();

        List<Map<String, Object>> stats = new ArrayList<>(rows.size());
        for (WearStatRow row : rows) {
            BigDecimal unitPrice = resolvePrice(user.id(), row.itemSource(), row.itemRefId());
            BigDecimal cpw = (unitPrice != null && row.wearCount() > 0)
                    ? unitPrice.divide(BigDecimal.valueOf(row.wearCount()), 0, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO;
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("itemSource", row.itemSource());
            item.put("itemRefId", row.itemRefId());
            item.put("wearCount", row.wearCount());
            item.put("lastWornAt", row.lastWornAt() == null ? null : row.lastWornAt().toString());
            item.put("costPerWear", cpw);
            stats.add(item);
        }
        return stats;
    }

    @PatchMapping("/calendar/{id}/worn")
    @Transactional
    public Map<String, Object> updateCalendarWorn(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long id,
            @RequestBody Map<String, Boolean> body
    ) {
        AuthenticatedUser user = identityApi.requireActiveUser(jwt.getSubject());
        boolean worn = body != null && Boolean.TRUE.equals(body.get("worn"));
        int updated = jdbcClient.sql("""
                UPDATE outfit_calendar_entries
                SET worn = :worn
                WHERE id = :id AND user_id = :uid
                """)
                .param("worn", worn)
                .param("id", id)
                .param("uid", user.id())
                .update();
        if (updated == 0) {
            throw new NotFoundException("CALENDAR_ENTRY_NOT_FOUND", "Không tìm thấy lịch phối đồ.");
        }
        return Map.of("id", id, "worn", worn);
    }

    @GetMapping("/calendar")
    public List<Map<String, Object>> listCalendar(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam LocalDate from,
            @RequestParam LocalDate to
    ) {
        AuthenticatedUser user = identityApi.requireActiveUser(jwt.getSubject());
        return jdbcClient.sql("""
                SELECT id, planned_date, title, occasion, weather_summary, items_json, worn
                FROM outfit_calendar_entries
                WHERE user_id = :uid AND planned_date BETWEEN :from AND :to
                ORDER BY planned_date ASC, id ASC
                """)
                .param("uid", user.id()).param("from", from).param("to", to)
                .query((rs, row) -> Map.<String, Object>of(
                        "id", rs.getLong("id"),
                        "plannedDate", rs.getDate("planned_date").toLocalDate().toString(),
                        "title", rs.getString("title") == null ? "" : rs.getString("title"),
                        "occasion", rs.getString("occasion") == null ? "" : rs.getString("occasion"),
                        "weatherSummary", rs.getString("weather_summary") == null ? "" : rs.getString("weather_summary"),
                        "itemsJson", rs.getString("items_json"),
                        "worn", rs.getBoolean("worn")
                )).list();
    }

    @PostMapping("/calendar")
    @Transactional
    public Map<String, Object> createCalendarEntry(@AuthenticationPrincipal Jwt jwt, @RequestBody CalendarEntryRequest req) {
        AuthenticatedUser user = identityApi.requireActiveUser(jwt.getSubject());
        String json = (req.itemsJson() == null || req.itemsJson().isBlank()) ? "[]" : req.itemsJson();
        jdbcClient.sql("""
                INSERT INTO outfit_calendar_entries (user_id, planned_date, title, occasion, weather_summary, items_json, worn)
                VALUES (:uid, :date, :title, :occ, :weather, :items, 0)
                """)
                .param("uid", user.id()).param("date", req.plannedDate())
                .param("title", req.title()).param("occ", req.occasion())
                .param("weather", req.weatherSummary()).param("items", json).update();
        return Map.of("created", true, "plannedDate", req.plannedDate().toString());
    }

    @DeleteMapping("/calendar/{id}")
    @Transactional
    public void deleteCalendarEntry(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        AuthenticatedUser user = identityApi.requireActiveUser(jwt.getSubject());
        jdbcClient.sql("DELETE FROM outfit_calendar_entries WHERE id = :id AND user_id = :uid")
                .param("id", id).param("uid", user.id()).update();
    }

    private BigDecimal resolvePrice(Long userId, String source, Long refId) {
        if ("PURCHASED".equals(source)) {
            return jdbcClient.sql("""
                    SELECT oi.unit_price FROM order_items oi
                    JOIN orders o ON o.id = oi.order_id
                    WHERE oi.id = :refId AND o.user_id = :uid
                    """).param("refId", refId).param("uid", userId).query(BigDecimal.class).optional().orElse(null);
        }
        return jdbcClient.sql("SELECT purchase_price FROM closet_items WHERE id = :refId AND user_id = :uid")
                .param("refId", refId).param("uid", userId).query(BigDecimal.class).optional().orElse(null);
    }

    private record WearStatRow(String itemSource, Long itemRefId, int wearCount, Instant lastWornAt) {}

    public record WearRequest(String itemSource, Long itemRefId) {}
    public record CalendarEntryRequest(LocalDate plannedDate, String title, String occasion, String weatherSummary, String itemsJson) {}
}
