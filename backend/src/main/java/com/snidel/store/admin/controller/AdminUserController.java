package com.snidel.store.admin.controller;

import com.snidel.store.admin.dto.request.AdminCreateUserRequest;
import com.snidel.store.admin.dto.request.AdminUpdateUserRequest;
import com.snidel.store.audit.service.AuditLogService;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.identity.domain.UserRole;
import com.snidel.store.identity.domain.UserStatus;
import com.snidel.store.identity.dto.response.UserProfileResponse;
import com.snidel.store.shared.dto.PageResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin/users")
@RequiredArgsConstructor
public class AdminUserController {

    private final IdentityApi identityApi;
    private final ObjectProvider<AuditLogService> auditLogServiceProvider;

    @GetMapping
    public PageResponse<UserProfileResponse> listUsers(
            @RequestParam(required = false) UserRole role,
            @RequestParam(required = false) UserStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return identityApi.listUsers(role, status, page, size);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public UserProfileResponse createUser(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody AdminCreateUserRequest request
    ) {
        UserProfileResponse created = identityApi.adminCreateUser(
                jwt.getSubject(),
                request.email(),
                request.fullName(),
                request.phone(),
                request.password(),
                request.role()
        );
        AuditLogService auditLog = auditLogServiceProvider.getIfAvailable();
        if (auditLog != null && jwt != null) {
            auditLog.record(
                    jwt.getSubject(),
                    "USER_CREATE",
                    "USER",
                    String.valueOf(created.id()),
                    null,
                    Map.of("email", created.email(), "role", created.role().name(), "status", created.status().name())
            );
        }
        return created;
    }

    @PatchMapping("/{userId}")
    public UserProfileResponse updateUser(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long userId,
            @RequestBody AdminUpdateUserRequest request
    ) {
        UserProfileResponse updated = identityApi.adminUpdateUser(
                jwt.getSubject(),
                userId,
                request != null ? request.role() : null,
                request != null ? request.status() : null
        );
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("email", updated.email());
        after.put("role", updated.role().name());
        after.put("status", updated.status().name());
        AuditLogService auditLog = auditLogServiceProvider.getIfAvailable();
        if (auditLog != null && jwt != null) {
            auditLog.record(
                    jwt.getSubject(),
                    "USER_ROLE_STATUS_CHANGE",
                    "USER",
                    String.valueOf(updated.id()),
                    null,
                    after
            );
        }
        return updated;
    }
}
