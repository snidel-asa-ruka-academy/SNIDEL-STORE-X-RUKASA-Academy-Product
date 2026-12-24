package com.snidel.store.voucher.controller;

import com.snidel.store.voucher.dto.request.VoucherPreviewRequest;
import com.snidel.store.voucher.dto.response.ActiveVoucherResponse;
import com.snidel.store.voucher.dto.response.VoucherPreviewResponse;
import com.snidel.store.voucher.service.VoucherService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/v1/vouchers")
@RequiredArgsConstructor
public class VoucherController {

    private final VoucherService voucherService;

    @GetMapping("/active")
    public List<ActiveVoucherResponse> listActive(
            @RequestParam(required = false) BigDecimal subtotal
    ) {
        return voucherService.listActive(subtotal);
    }

    @PostMapping("/preview")
    public VoucherPreviewResponse preview(@Valid @RequestBody VoucherPreviewRequest request) {
        return voucherService.preview(request);
    }
}
