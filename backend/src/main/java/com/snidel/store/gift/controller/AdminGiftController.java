package com.snidel.store.gift.controller;

import com.snidel.store.gift.dto.response.AdminGiftSummaryResponse;
import com.snidel.store.gift.service.GiftService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/gifts")
@PreAuthorize("hasAnyRole('ADMIN', 'CSKH', 'MERCHANDISER')")
@RequiredArgsConstructor
public class AdminGiftController {

    private final GiftService giftService;

    @GetMapping
    public List<AdminGiftSummaryResponse> listGifts(
            @RequestParam(required = false) String status
    ) {
        return giftService.listAdminGifts(status);
    }
}
