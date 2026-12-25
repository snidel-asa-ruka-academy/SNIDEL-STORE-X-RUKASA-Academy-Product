package com.snidel.store.cms;

import com.snidel.store.audit.service.AuditLogService;
import com.snidel.store.shared.cache.BoundedTtlCache;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * F16 — Dynamic Editorial CMS blocks (Drop Countdown, Hero, Announcement, Showrooms, Hotspots).
 */
@RestController
@RequiredArgsConstructor
public class EditorialCmsController {

    private final JdbcClient jdbcClient;
    private final ObjectProvider<AuditLogService> auditLogProvider;
    private final BoundedTtlCache<List<CmsBlockView>> publicBlocksCache = new BoundedTtlCache<>(32, 60_000L);

    @GetMapping("/api/v1/cms/blocks")
    public ResponseEntity<List<CmsBlockView>> getPublicBlocks(@RequestParam(required = false) String keys) {
        String cacheKey = (keys == null || keys.isBlank()) ? "__ALL__" : keys.trim().toUpperCase();
        List<CmsBlockView> blocks = publicBlocksCache.getOrLoad(cacheKey, () -> {
            if (keys == null || keys.isBlank()) {
                return jdbcClient.sql("""
                        SELECT block_key, title, payload_json, active, updated_at
                        FROM editorial_blocks WHERE active = 1 ORDER BY id ASC
                        """).query(EditorialCmsController::mapRow).list();
            }
            List<String> keyList = Arrays.stream(keys.split(","))
                    .map(String::trim).filter(s -> !s.isEmpty()).toList();
            if (keyList.isEmpty()) {
                return List.of();
            }
            return jdbcClient.sql("""
                    SELECT block_key, title, payload_json, active, updated_at
                    FROM editorial_blocks WHERE active = 1 AND block_key IN (:keys) ORDER BY id ASC
                    """).param("keys", keyList).query(EditorialCmsController::mapRow).list();
        });
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(60, TimeUnit.SECONDS).cachePublic())
                .body(blocks);
    }

    @GetMapping("/api/v1/admin/cms/blocks")
    @PreAuthorize("hasAnyRole('ADMIN', 'MERCHANDISER')")
    public List<CmsBlockView> getAdminBlocks() {
        return jdbcClient.sql("""
                SELECT block_key, title, payload_json, active, updated_at
                FROM editorial_blocks ORDER BY id ASC
                """).query(EditorialCmsController::mapRow).list();
    }

    @PutMapping("/api/v1/admin/cms/blocks/{key}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MERCHANDISER')")
    @Transactional
    public CmsBlockView updateBlock(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String key,
            @RequestBody UpdateCmsBlockRequest request
    ) {
        if (request == null || request.payloadJson() == null || request.payloadJson().isBlank()) {
            throw new BadRequestException("INVALID_CMS_PAYLOAD", "payloadJson không được để trống.", "payloadJson");
        }
        String lower = request.payloadJson().toLowerCase();
        if (lower.contains("javascript:") || lower.contains("data:text/html")) {
            throw new BadRequestException("UNSAFE_CMS_URL", "Nội dung CMS không được chứa URL nguy hiểm.", "payloadJson");
        }
        int updated = jdbcClient.sql("""
                UPDATE editorial_blocks
                SET title = COALESCE(:title, title),
                    payload_json = :payload,
                    active = COALESCE(:active, active)
                WHERE block_key = :key
                """)
                .param("title", request.title())
                .param("payload", request.payloadJson())
                .param("active", request.active())
                .param("key", key.trim().toUpperCase())
                .update();
        if (updated == 0) {
            throw new NotFoundException("CMS_BLOCK_NOT_FOUND", "Không tìm thấy block CMS: " + key);
        }
        publicBlocksCache.evictAll();
        AuditLogService audit = auditLogProvider.getIfAvailable();
        if (audit != null && jwt != null) {
            audit.record(jwt.getSubject(), "CMS_UPDATE", "CMS_BLOCK", key.trim().toUpperCase(),
                    null, Map.of("active", request.active() == null ? true : request.active()));
        }
        return jdbcClient.sql("""
                SELECT block_key, title, payload_json, active, updated_at
                FROM editorial_blocks WHERE block_key = :key
                """).param("key", key.trim().toUpperCase()).query(EditorialCmsController::mapRow).single();
    }

    private static CmsBlockView mapRow(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        return new CmsBlockView(
                rs.getString("block_key"),
                rs.getString("title"),
                rs.getString("payload_json"),
                rs.getBoolean("active"),
                rs.getTimestamp("updated_at").toInstant().toString()
        );
    }

    public record CmsBlockView(String blockKey, String title, String payloadJson, boolean active, String updatedAt) {}
    public record UpdateCmsBlockRequest(String title, String payloadJson, Boolean active) {}
}
