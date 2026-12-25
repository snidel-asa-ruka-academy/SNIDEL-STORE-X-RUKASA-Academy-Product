package com.snidel.store.review.controller;

import com.snidel.store.review.domain.ReviewStatus;
import com.snidel.store.review.dto.request.UpdateReviewStatusRequest;
import com.snidel.store.review.dto.response.AdminReviewResponse;
import com.snidel.store.review.service.ReviewService;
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
@RequestMapping("/api/v1/admin/reviews")
@PreAuthorize("hasAnyRole('ADMIN', 'CSKH')")
@RequiredArgsConstructor
public class AdminReviewController {

    private final ReviewService reviewService;

    @GetMapping
    public List<AdminReviewResponse> listReviews(
            @RequestParam(required = false) ReviewStatus status
    ) {
        return reviewService.listAdminReviews(status);
    }

    @PatchMapping("/{id}/status")
    public AdminReviewResponse updateReviewStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateReviewStatusRequest request
    ) {
        return reviewService.updateReviewStatus(id, request.status());
    }
}
