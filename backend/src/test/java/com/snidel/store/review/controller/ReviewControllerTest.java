package com.snidel.store.review.controller;

import com.snidel.store.review.domain.FitFeedback;
import com.snidel.store.review.domain.ReviewStatus;
import com.snidel.store.review.dto.response.AdminReviewResponse;
import com.snidel.store.review.dto.response.ProductReviewResponse;
import com.snidel.store.review.dto.response.ProductReviewsSummaryResponse;
import com.snidel.store.review.dto.response.ReviewEligibilityResponse;
import com.snidel.store.review.service.ReviewService;
import com.snidel.store.shared.config.SecurityConfig;
import com.snidel.store.shared.exception.ConflictException;
import com.snidel.store.shared.exception.ForbiddenException;
import com.snidel.store.shared.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {ReviewController.class, AdminReviewController.class})
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = {
        "app.cors.allowed-origins=http://localhost:5173",
        "app.firebase.project-id=snidel-store-test",
        "app.firebase.jwk-set-uri=https://example.com/jwks"
})
class ReviewControllerTest {

    private static final String SLUG = "ao-tweed-greige";
    private static final Instant CREATED_AT = Instant.parse("2026-12-01T10:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ReviewService reviewService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private static ProductReviewResponse publicReview() {
        return new ProductReviewResponse(
                100L, "Nguyen An", 5, FitFeedback.TRUE_TO_SIZE, "M", 162, 50,
                "Rất đẹp", true, CREATED_AT);
    }

    private static AdminReviewResponse adminReview(ReviewStatus status) {
        return new AdminReviewResponse(
                100L, 11L, "Áo tweed greige", SLUG, "Nguyen An", 5, FitFeedback.TRUE_TO_SIZE,
                "M", 162, 50, "Rất đẹp", status, true, CREATED_AT);
    }

    @Test
    void publicReviews_withoutToken_returns200() throws Exception {
        when(reviewService.getPublicReviews(SLUG)).thenReturn(new ProductReviewsSummaryResponse(
                new BigDecimal("4.5"),
                2L,
                Map.of("1", 0L, "2", 0L, "3", 0L, "4", 1L, "5", 1L),
                Map.of(FitFeedback.RUNS_SMALL, 0L, FitFeedback.TRUE_TO_SIZE, 2L, FitFeedback.RUNS_LARGE, 0L),
                List.of(publicReview())
        ));

        mockMvc.perform(get("/api/v1/products/{slug}/reviews", SLUG))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.averageRating").value(4.5))
                .andExpect(jsonPath("$.totalCount").value(2))
                .andExpect(jsonPath("$.ratingCounts['5']").value(1))
                .andExpect(jsonPath("$.fitCounts.TRUE_TO_SIZE").value(2))
                .andExpect(jsonPath("$.reviews[0].reviewerName").value("Nguyen An"))
                .andExpect(jsonPath("$.reviews[0].verifiedPurchase").value(true));
    }

    @Test
    void eligibility_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/products/{slug}/reviews/eligibility", SLUG))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        verifyNoInteractions(reviewService);
    }

    @Test
    void eligibility_withToken_returns200() throws Exception {
        when(reviewService.getEligibility(SLUG, "fire-uid-1"))
                .thenReturn(new ReviewEligibilityResponse(true, false, "M", null));

        mockMvc.perform(get("/api/v1/products/{slug}/reviews/eligibility", SLUG)
                        .with(jwt().jwt(j -> j.subject("fire-uid-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eligible").value(true))
                .andExpect(jsonPath("$.alreadyReviewed").value(false))
                .andExpect(jsonPath("$.purchasedSize").value("M"));
    }

    @Test
    void createReview_withToken_returns201() throws Exception {
        when(reviewService.createReview(eq(SLUG), eq("fire-uid-1"), any())).thenReturn(publicReview());

        mockMvc.perform(post("/api/v1/products/{slug}/reviews", SLUG)
                        .with(jwt().jwt(j -> j.subject("fire-uid-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "rating": 5,
                                  "fitFeedback": "TRUE_TO_SIZE",
                                  "heightCm": 162,
                                  "weightKg": 50,
                                  "comment": "Rất đẹp"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(100))
                .andExpect(jsonPath("$.fitFeedback").value("TRUE_TO_SIZE"))
                .andExpect(jsonPath("$.verifiedPurchase").value(true));
    }

    @Test
    void createReview_notPurchased_returns403() throws Exception {
        when(reviewService.createReview(eq(SLUG), eq("fire-uid-1"), any()))
                .thenThrow(new ForbiddenException("REVIEW_NOT_PURCHASED", "Bạn cần mua sản phẩm này trước khi đánh giá."));

        mockMvc.perform(post("/api/v1/products/{slug}/reviews", SLUG)
                        .with(jwt().jwt(j -> j.subject("fire-uid-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"rating": 5, "fitFeedback": "TRUE_TO_SIZE", "comment": "Rất đẹp"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("REVIEW_NOT_PURCHASED"));
    }

    @Test
    void createReview_duplicate_returns409() throws Exception {
        when(reviewService.createReview(eq(SLUG), eq("fire-uid-1"), any()))
                .thenThrow(new ConflictException("REVIEW_ALREADY_EXISTS", "Bạn đã đánh giá sản phẩm này rồi."));

        mockMvc.perform(post("/api/v1/products/{slug}/reviews", SLUG)
                        .with(jwt().jwt(j -> j.subject("fire-uid-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"rating": 5, "fitFeedback": "TRUE_TO_SIZE", "comment": "Rất đẹp"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REVIEW_ALREADY_EXISTS"));
    }

    @Test
    void adminListReviews_asCustomer_returns403() throws Exception {
        mockMvc.perform(get("/api/v1/admin/reviews")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isForbidden());
        verifyNoInteractions(reviewService);
    }

    @Test
    void adminListReviews_asAdmin_returns200() throws Exception {
        when(reviewService.listAdminReviews(ReviewStatus.HIDDEN)).thenReturn(List.of(adminReview(ReviewStatus.HIDDEN)));

        mockMvc.perform(get("/api/v1/admin/reviews")
                        .param("status", "HIDDEN")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(100))
                .andExpect(jsonPath("$[0].productSlug").value(SLUG))
                .andExpect(jsonPath("$[0].status").value("HIDDEN"));
    }

    @Test
    void adminUpdateReviewStatus_asAdmin_returns200() throws Exception {
        when(reviewService.updateReviewStatus(100L, ReviewStatus.HIDDEN))
                .thenReturn(adminReview(ReviewStatus.HIDDEN));

        mockMvc.perform(patch("/api/v1/admin/reviews/{id}/status", 100L)
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"HIDDEN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("HIDDEN"));
        verify(reviewService).updateReviewStatus(100L, ReviewStatus.HIDDEN);
    }

    @Test
    void adminUpdateReviewStatus_asStaff_returns403() throws Exception {
        mockMvc.perform(patch("/api/v1/admin/reviews/{id}/status", 100L)
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_STAFF")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"HIDDEN\"}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(reviewService);
    }
}
