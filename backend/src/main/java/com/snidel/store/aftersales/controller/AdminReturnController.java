package com.snidel.store.aftersales.controller;

import com.snidel.store.aftersales.domain.ReturnRequestStatus;
import com.snidel.store.aftersales.dto.request.UpdateReturnStatusRequest;
import com.snidel.store.aftersales.dto.response.ReturnRequestResponse;
import com.snidel.store.aftersales.service.ReturnRequestService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/returns")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminReturnController {

    private final ReturnRequestService returnRequestService;

    @GetMapping
    public List<ReturnRequestResponse> listReturns(
            @RequestParam(required = false) ReturnRequestStatus status
    ) {
        return returnRequestService.listAdminReturns(status);
    }

    @PatchMapping("/{id}/status")
    public ReturnRequestResponse updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateReturnStatusRequest request
    ) {
        return returnRequestService.updateStatus(id, request);
    }
}
