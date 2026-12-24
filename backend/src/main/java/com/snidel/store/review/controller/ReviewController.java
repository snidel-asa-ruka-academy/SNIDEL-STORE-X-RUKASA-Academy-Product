package com.snidel.store.review.controller;

import com.snidel.store.review.dto.request.CreateReviewRequest;
import com.snidel.store.review.dto.response.ProductReviewResponse;
import com.snidel.store.review.dto.response.ProductReviewsSummaryResponse;
import com.snidel.store.review.dto.response.ReviewEligibilityResponse;
import com.snidel.store.review.service.ReviewService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/products/{slug}/reviews")
@RequiredArgsConstructor
public class ReviewController {

    private final ReviewService reviewService;

    @GetMapping
    public ProductReviewsSummaryResponse getReviews(@PathVariable String slug) {
        return reviewService.getPublicReviews(slug);
    }

    @GetMapping("/eligibility")
    public ReviewEligibilityResponse getEligibility(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String slug
    ) {
        return reviewService.getEligibility(slug, jwt.getSubject());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProductReviewResponse createReview(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String slug,
            @Valid @RequestBody CreateReviewRequest request
    ) {
        return reviewService.createReview(slug, jwt.getSubject(), request);
    }
}
