package com.snidel.store.voucher.controller;

import com.snidel.store.voucher.dto.request.UpdateVoucherStatusRequest;
import com.snidel.store.voucher.dto.request.UpsertVoucherRequest;
import com.snidel.store.voucher.dto.response.VoucherResponse;
import com.snidel.store.voucher.service.VoucherService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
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

@RestController
@RequestMapping("/api/v1/admin/vouchers")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminVoucherController {

    private final VoucherService voucherService;

    @GetMapping
    public List<VoucherResponse> listVouchers() {
        return voucherService.listAdmin();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public VoucherResponse createVoucher(@Valid @RequestBody UpsertVoucherRequest request) {
        return voucherService.create(request);
    }

    @PutMapping("/{id}")
    public VoucherResponse updateVoucher(
            @PathVariable Long id,
            @Valid @RequestBody UpsertVoucherRequest request
    ) {
        return voucherService.update(id, request);
    }

    @PatchMapping("/{id}/status")
    public VoucherResponse updateVoucherStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateVoucherStatusRequest request
    ) {
        return voucherService.updateStatus(id, request.active());
    }
}
