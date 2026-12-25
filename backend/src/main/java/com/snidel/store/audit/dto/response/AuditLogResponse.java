package com.snidel.store.audit.dto.response;

import com.snidel.store.audit.entity.AdminAuditLog;

import java.time.Instant;

public record AuditLogResponse(
        Long id,
        Long actorUserId,
        String actorEmail,
        String actorRole,
        String action,
        String entityType,
        String entityId,
        String beforeSnapshot,
        String afterSnapshot,
        String ipAddress,
        String userAgent,
        Instant createdAt
) {
    public static AuditLogResponse from(AdminAuditLog log) {
        return new AuditLogResponse(
                log.getId(),
                log.getActorUserId(),
                log.getActorEmail(),
                log.getActorRole(),
                log.getAction(),
                log.getEntityType(),
                log.getEntityId(),
                log.getBeforeSnapshot(),
                log.getAfterSnapshot(),
                log.getIpAddress(),
                log.getUserAgent(),
                log.getCreatedAt()
        );
    }
}
