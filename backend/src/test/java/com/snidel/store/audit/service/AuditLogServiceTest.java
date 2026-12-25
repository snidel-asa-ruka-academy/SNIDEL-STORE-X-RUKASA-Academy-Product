package com.snidel.store.audit.service;

import com.snidel.store.audit.entity.AdminAuditLog;
import com.snidel.store.audit.repository.AdminAuditLogRepository;
import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.identity.domain.UserRole;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuditLogServiceTest {

    @Mock private AdminAuditLogRepository repository;
    @Mock private IdentityApi identityApi;

    @Test
    void record_redactsSensitiveKeysAndCapturesActorRole() {
        JsonMapper jsonMapper = JsonMapper.builder().build();
        AuditLogService service = new AuditLogService(repository, identityApi, jsonMapper);
        when(identityApi.requireActiveUser("admin-uid"))
                .thenReturn(new AuthenticatedUser(1L, "admin-uid", "admin@snidel.vn", "Admin", "ADMIN", true));

        service.record("admin-uid", "USER_CREATE", "USER", "42",
                null, Map.of("email", "cskh@snidel.vn", "password", "super-secret", "token", "abc"));

        ArgumentCaptor<AdminAuditLog> captor = ArgumentCaptor.forClass(AdminAuditLog.class);
        verify(repository).save(captor.capture());
        AdminAuditLog saved = captor.getValue();
        assertThat(saved.getActorEmail()).isEqualTo("admin@snidel.vn");
        assertThat(saved.getActorRole()).isEqualTo("ADMIN");
        assertThat(saved.getAfterSnapshot()).contains("[REDACTED]");
        assertThat(saved.getAfterSnapshot()).doesNotContain("super-secret");
        assertThat(saved.getAfterSnapshot()).doesNotContain("\"abc\"");
    }
}
