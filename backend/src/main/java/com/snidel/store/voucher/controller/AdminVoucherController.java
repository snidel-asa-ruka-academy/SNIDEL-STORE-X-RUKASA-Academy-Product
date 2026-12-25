package com.snidel.store.voucher.controller;

import com.snidel.store.audit.service.AuditLogService;
import com.snidel.store.voucher.dto.request.UpdateVoucherStatusRequest;
import com.snidel.store.voucher.dto.request.UpsertVoucherRequest;
import com.snidel.store.voucher.dto.response.VoucherResponse;
import com.snidel.store.voucher.service.VoucherService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin/vouchers")
@PreAuthorize("hasAnyRole('ADMIN', 'MERCHANDISER')")
@RequiredArgsConstructor
public class AdminVoucherController {

    private final VoucherService voucherService;
    private final ObjectProvider<AuditLogService> auditLogServiceProvider;

    @GetMapping
    public List<VoucherResponse> listVouchers() {
        return voucherService.listAdmin();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public VoucherResponse createVoucher(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody UpsertVoucherRequest request
    ) {
        VoucherResponse created = voucherService.create(request);
        recordAudit(jwt, "VOUCHER_UPSERT", String.valueOf(created.id()),
                Map.of("code", created.code(), "active", created.active()));
        return created;
    }

    @PutMapping("/{id}")
    public VoucherResponse updateVoucher(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long id,
            @Valid @RequestBody UpsertVoucherRequest request
    ) {
        VoucherResponse updated = voucherService.update(id, request);
        recordAudit(jwt, "VOUCHER_UPSERT", String.valueOf(id),
                Map.of("code", updated.code(), "active", updated.active()));
        return updated;
    }

    @PatchMapping("/{id}/status")
    public VoucherResponse updateVoucherStatus(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long id,
            @Valid @RequestBody UpdateVoucherStatusRequest request
    ) {
        VoucherResponse updated = voucherService.updateStatus(id, request.active());
        recordAudit(jwt, "VOUCHER_UPSERT", String.valueOf(id),
                Map.of("code", updated.code(), "active", updated.active()));
        return updated;
    }

    private void recordAudit(Jwt jwt, String action, String entityId, Map<String, Object> after) {
        AuditLogService auditLog = auditLogServiceProvider.getIfAvailable();
        if (auditLog != null && jwt != null) {
            auditLog.record(jwt.getSubject(), action, "VOUCHER", entityId, null, after);
        }
    }
}
