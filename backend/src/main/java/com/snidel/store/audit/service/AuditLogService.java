package com.snidel.store.audit.service;

import com.snidel.store.audit.dto.response.AuditLogResponse;
import com.snidel.store.audit.entity.AdminAuditLog;
import com.snidel.store.audit.repository.AdminAuditLogRepository;
import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.shared.dto.PageResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuditLogService {

    private static final Set<String> REDACTED_KEYS = Set.of(
            "password", "passwordhash", "secret", "token", "accesstoken",
            "refreshtoken", "apikey", "signature", "authorization"
    );

    private final AdminAuditLogRepository repository;
    private final IdentityApi identityApi;
    private final JsonMapper jsonMapper;

    @Transactional
    public void record(
            String actorFirebaseUid,
            String action,
            String entityType,
            String entityId,
            Object beforeSnapshot,
            Object afterSnapshot
    ) {
        AuthenticatedUser actor = resolveActor(actorFirebaseUid);
        String ip = null;
        String userAgent = null;
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            HttpServletRequest req = attrs.getRequest();
            ip = extractIp(req);
            String ua = req.getHeader("User-Agent");
            userAgent = ua == null ? null : (ua.length() > 255 ? ua.substring(0, 255) : ua);
        }

        AdminAuditLog entry = AdminAuditLog.builder()
                .actorUserId(actor != null ? actor.id() : null)
                .actorEmail(actor != null && actor.email() != null ? actor.email() : "system")
                .actorRole(actor != null && actor.role() != null ? actor.role() : "SYSTEM")
                .action(action)
                .entityType(entityType)
                .entityId(entityId == null ? "" : entityId)
                .beforeSnapshot(toSafeJson(beforeSnapshot))
                .afterSnapshot(toSafeJson(afterSnapshot))
                .ipAddress(ip)
                .userAgent(userAgent)
                .build();
        repository.save(entry);
    }

    @Transactional(readOnly = true)
    public PageResponse<AuditLogResponse> search(
            String action,
            String entityType,
            String actorEmail,
            Instant from,
            Instant to,
            int page,
            int size
    ) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        Page<AuditLogResponse> result = repository.search(
                blankToNull(action),
                blankToNull(entityType),
                blankToNull(actorEmail),
                from,
                to,
                PageRequest.of(safePage, safeSize)
        ).map(AuditLogResponse::from);
        return PageResponse.from(result);
    }

    private AuthenticatedUser resolveActor(String firebaseUid) {
        if (firebaseUid == null || firebaseUid.isBlank()) {
            return null;
        }
        try {
            return identityApi.requireActiveUser(firebaseUid);
        } catch (Exception ex) {
            return null;
        }
    }

    private String toSafeJson(Object snapshot) {
        if (snapshot == null) {
            return null;
        }
        try {
            Object sanitized = snapshot instanceof Map<?, ?> map ? redactMap(map) : snapshot;
            return jsonMapper.writeValueAsString(sanitized);
        } catch (Exception ex) {
            log.warn("Không thể serialize audit snapshot: {}", ex.getMessage());
            return null;
        }
    }

    private static Map<String, Object> redactMap(Map<?, ?> input) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : input.entrySet()) {
            String key = String.valueOf(entry.getKey());
            String normalized = key.toLowerCase(Locale.ROOT).replace("_", "").replace("-", "");
            if (REDACTED_KEYS.contains(normalized)) {
                out.put(key, "[REDACTED]");
            } else if (entry.getValue() instanceof Map<?, ?> nested) {
                out.put(key, redactMap(nested));
            } else {
                out.put(key, entry.getValue());
            }
        }
        return out;
    }

    private static String extractIp(HttpServletRequest req) {
        String fwd = req.getHeader("X-Forwarded-For");
        String ip = (fwd != null && !fwd.isBlank()) ? fwd.split(",")[0].trim() : req.getRemoteAddr();
        if (ip == null || ip.isBlank()) {
            return null;
        }
        return ip.length() > 64 ? ip.substring(0, 64) : ip;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
