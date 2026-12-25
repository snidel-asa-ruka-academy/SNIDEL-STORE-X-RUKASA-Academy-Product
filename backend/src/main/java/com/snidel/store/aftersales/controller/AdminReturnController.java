package com.snidel.store.aftersales.controller;

import com.snidel.store.aftersales.domain.ReturnRequestStatus;
import com.snidel.store.aftersales.dto.request.UpdateReturnStatusRequest;
import com.snidel.store.aftersales.dto.response.ReturnRequestResponse;
import com.snidel.store.aftersales.service.ReturnRequestService;
import com.snidel.store.audit.service.AuditLogService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin/returns")
@PreAuthorize("hasAnyRole('ADMIN', 'CSKH')")
@RequiredArgsConstructor
public class AdminReturnController {

    private final ReturnRequestService returnRequestService;
    private final ObjectProvider<AuditLogService> auditLogServiceProvider;

    @GetMapping
    public List<ReturnRequestResponse> listReturns(
            @RequestParam(required = false) ReturnRequestStatus status
    ) {
        return returnRequestService.listAdminReturns(status);
    }

    @PatchMapping("/{id}/status")
    public ReturnRequestResponse updateStatus(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long id,
            @Valid @RequestBody UpdateReturnStatusRequest request
    ) {
        ReturnRequestResponse updated = returnRequestService.updateStatus(id, request);
        AuditLogService auditLog = auditLogServiceProvider.getIfAvailable();
        if (auditLog != null && jwt != null) {
            Map<String, Object> after = new LinkedHashMap<>();
            after.put("status", updated.status().name());
            if (request.refundMode() != null) after.put("refundMode", request.refundMode());
            if (request.refundAmount() != null) after.put("refundAmount", request.refundAmount());
            auditLog.record(jwt.getSubject(), "RETURN_STATUS_UPDATE", "RETURN_REQUEST", String.valueOf(id), null, after);
        }
        return updated;
    }
}
