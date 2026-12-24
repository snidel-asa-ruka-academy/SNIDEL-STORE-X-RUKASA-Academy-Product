package com.snidel.store.catalog.controller;

import com.snidel.store.catalog.dto.response.VibeSearchResponse;
import com.snidel.store.catalog.service.VibeSearchService;
import com.snidel.store.shared.exception.BadRequestException;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/products")
@RequiredArgsConstructor
public class VibeSearchController {

    private static final int MAX_QUERY_LENGTH = 240;

    private final VibeSearchService vibeSearchService;

    @GetMapping("/vibe-search")
    public VibeSearchResponse search(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "6") int limit
    ) {
        String trimmed = q == null ? "" : q.trim();
        if (trimmed.isEmpty()) {
            throw new BadRequestException(
                    "VIBE_QUERY_REQUIRED",
                    "Vui lòng nhập mô tả phong cách hoặc bối cảnh.",
                    "q"
            );
        }
        if (trimmed.length() > MAX_QUERY_LENGTH) {
            throw new BadRequestException(
                    "VIBE_QUERY_TOO_LONG",
                    "Mô tả tìm kiếm tối đa 240 ký tự.",
                    "q"
            );
        }
        return vibeSearchService.search(trimmed, limit);
    }
}
