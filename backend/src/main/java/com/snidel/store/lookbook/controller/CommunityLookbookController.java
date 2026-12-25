package com.snidel.store.lookbook.controller;

import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * F07 — Community My Select Feed, Likes, Clone, Follow & Styling Challenges.
 */
@RestController
@RequiredArgsConstructor
public class CommunityLookbookController {

    private static final SecureRandom RANDOM = new SecureRandom();
    private final JdbcClient jdbcClient;
    private final IdentityApi identityApi;

    @GetMapping("/api/v1/lookbooks/feed")
    public List<FeedLookbookView> getFeed(
            @RequestParam(required = false) String occasion,
            @RequestParam(required = false) String editionCode,
            @RequestParam(required = false) Integer heightMin,
            @RequestParam(required = false) Integer heightMax,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "12") int size
    ) {
        int safeSize = Math.min(Math.max(1, size), 24);
        int offset = Math.max(0, page) * safeSize;
        String sql = """
                SELECT ul.id, ul.share_slug, ul.title, ul.description, ul.edition_code,
                       ul.occasion_tag, ul.creator_height_cm, ul.creator_weight_kg,
                       ul.like_count, ul.view_count, ul.featured, ul.user_id, u.full_name AS creator_name,
                       ul.created_at
                FROM user_lookbooks ul
                JOIN users u ON u.id = ul.user_id
                WHERE ul.is_public = 1
                  AND (:occasion IS NULL OR ul.occasion_tag = :occasion)
                  AND (:editionCode IS NULL OR ul.edition_code = :editionCode)
                  AND (:hMin IS NULL OR ul.creator_height_cm >= :hMin)
                  AND (:hMax IS NULL OR ul.creator_height_cm <= :hMax)
                ORDER BY ul.featured DESC, ul.like_count DESC, ul.created_at DESC, ul.id DESC
                LIMIT :limit OFFSET :offset
                """;
        return jdbcClient.sql(sql)
                .param("occasion", blankToNull(occasion))
                .param("editionCode", blankToNull(editionCode))
                .param("hMin", heightMin)
                .param("hMax", heightMax)
                .param("limit", safeSize)
                .param("offset", offset)
                .query((rs, row) -> new FeedLookbookView(
                        rs.getLong("id"), rs.getString("share_slug"), rs.getString("title"),
                        rs.getString("description"), rs.getString("edition_code"), rs.getString("occasion_tag"),
                        rs.getObject("creator_height_cm", Integer.class), rs.getObject("creator_weight_kg", Integer.class),
                        rs.getInt("like_count"), rs.getInt("view_count"), rs.getBoolean("featured"),
                        rs.getLong("user_id"), rs.getString("creator_name"),
                        rs.getTimestamp("created_at").toInstant()
                )).list();
    }

    @PostMapping("/api/v1/lookbooks/{slug}/like")
    @Transactional
    public Map<String, Object> toggleLike(@AuthenticationPrincipal Jwt jwt, @PathVariable String slug) {
        AuthenticatedUser user = identityApi.requireActiveUser(jwt.getSubject());
        Long lookbookId = jdbcClient.sql("SELECT id FROM user_lookbooks WHERE share_slug = :slug AND is_public = 1")
                .param("slug", slug).query(Long.class).optional()
                .orElseThrow(() -> new NotFoundException("LOOKBOOK_NOT_FOUND", "Không tìm thấy lookbook."));
        int deleted = jdbcClient.sql("DELETE FROM lookbook_likes WHERE lookbook_id = :lid AND user_id = :uid")
                .param("lid", lookbookId).param("uid", user.id()).update();
        boolean liked;
        if (deleted > 0) {
            jdbcClient.sql("UPDATE user_lookbooks SET like_count = GREATEST(0, like_count - 1) WHERE id = :lid")
                    .param("lid", lookbookId).update();
            liked = false;
        } else {
            jdbcClient.sql("INSERT INTO lookbook_likes (lookbook_id, user_id) VALUES (:lid, :uid)")
                    .param("lid", lookbookId).param("uid", user.id()).update();
            jdbcClient.sql("UPDATE user_lookbooks SET like_count = like_count + 1 WHERE id = :lid")
                    .param("lid", lookbookId).update();
            liked = true;
        }
        Integer count = jdbcClient.sql("SELECT like_count FROM user_lookbooks WHERE id = :lid")
                .param("lid", lookbookId).query(Integer.class).single();
        return Map.of("liked", liked, "likeCount", count);
    }

    @PostMapping("/api/v1/lookbooks/{slug}/clone")
    @Transactional
    public Map<String, Object> cloneLookbook(@AuthenticationPrincipal Jwt jwt, @PathVariable String slug) {
        AuthenticatedUser user = identityApi.requireActiveUser(jwt.getSubject());
        var source = jdbcClient.sql("SELECT id, title, description, edition_code FROM user_lookbooks WHERE share_slug = :slug AND is_public = 1")
                .param("slug", slug)
                .query((rs, row) -> Map.of(
                        "id", rs.getLong("id"),
                        "title", rs.getString("title"),
                        "description", rs.getString("description") == null ? "" : rs.getString("description"),
                        "edition", rs.getString("edition_code") == null ? "" : rs.getString("edition_code")
                )).optional()
                .orElseThrow(() -> new NotFoundException("LOOKBOOK_NOT_FOUND", "Không tìm thấy lookbook."));
        String newSlug = "sel-" + Integer.toHexString(RANDOM.nextInt());
        jdbcClient.sql("""
                INSERT INTO user_lookbooks (user_id, share_slug, title, description, edition_code, is_public)
                VALUES (:uid, :slug, :title, :desc, :ed, 0)
                """)
                .param("uid", user.id()).param("slug", newSlug)
                .param("title", source.get("title") + " (Bản sao)")
                .param("desc", source.get("description"))
                .param("ed", ((String) source.get("edition")).isEmpty() ? null : source.get("edition"))
                .update();
        Long newId = jdbcClient.sql("SELECT id FROM user_lookbooks WHERE share_slug = :slug")
                .param("slug", newSlug).query(Long.class).single();
        jdbcClient.sql("""
                INSERT INTO user_lookbook_items (lookbook_id, product_id, display_order, note)
                SELECT :newId, product_id, display_order, note FROM user_lookbook_items WHERE lookbook_id = :srcId
                """).param("newId", newId).param("srcId", source.get("id")).update();
        return Map.of("id", newId, "shareSlug", newSlug);
    }

    @PostMapping("/api/v1/creators/{userId}/follow")
    @Transactional
    public Map<String, Object> toggleFollow(@AuthenticationPrincipal Jwt jwt, @PathVariable Long userId) {
        AuthenticatedUser user = identityApi.requireActiveUser(jwt.getSubject());
        if (user.id().equals(userId)) {
            throw new BadRequestException("SELF_FOLLOW_NOT_ALLOWED", "Không thể tự theo dõi chính mình.", "userId");
        }
        int deleted = jdbcClient.sql("DELETE FROM creator_follows WHERE follower_user_id = :fid AND creator_user_id = :cid")
                .param("fid", user.id()).param("cid", userId).update();
        boolean following = false;
        if (deleted == 0) {
            jdbcClient.sql("INSERT INTO creator_follows (follower_user_id, creator_user_id) VALUES (:fid, :cid)")
                    .param("fid", user.id()).param("cid", userId).update();
            following = true;
        }
        return Map.of("following", following, "creatorUserId", userId);
    }

    @GetMapping("/api/v1/challenges/active")
    public List<Map<String, Object>> activeChallenges() {
        return jdbcClient.sql("""
                SELECT id, slug, title, brief, edition_code, cover_image_url, starts_at, ends_at
                FROM styling_challenges WHERE active = 1 ORDER BY starts_at DESC, id DESC
                """).query((rs, row) -> Map.<String, Object>of(
                "id", rs.getLong("id"), "slug", rs.getString("slug"),
                "title", rs.getString("title"), "brief", rs.getString("brief"),
                "editionCode", rs.getString("edition_code") == null ? "" : rs.getString("edition_code"),
                "startsAt", rs.getTimestamp("starts_at").toInstant().toString(),
                "endsAt", rs.getTimestamp("ends_at").toInstant().toString()
        )).list();
    }

    @PatchMapping("/api/v1/admin/lookbooks/{id}/moderation")
    @PreAuthorize("hasAnyRole('ADMIN', 'MERCHANDISER')")
    @Transactional
    public Map<String, Object> moderate(@PathVariable Long id, @RequestBody Map<String, Boolean> body) {
        if (body.containsKey("featured")) {
            jdbcClient.sql("UPDATE user_lookbooks SET featured = :f WHERE id = :id")
                    .param("f", Boolean.TRUE.equals(body.get("featured"))).param("id", id).update();
        }
        if (body.containsKey("isPublic")) {
            jdbcClient.sql("UPDATE user_lookbooks SET is_public = :p WHERE id = :id")
                    .param("p", Boolean.TRUE.equals(body.get("isPublic"))).param("id", id).update();
        }
        return Map.of("id", id, "updated", true);
    }

    private static String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }

    public record FeedLookbookView(Long id, String shareSlug, String title, String description, String editionCode,
                                   String occasionTag, Integer creatorHeightCm, Integer creatorWeightKg,
                                   int likeCount, int viewCount, boolean featured, Long creatorUserId,
                                   String creatorName, Instant createdAt) {}
}
