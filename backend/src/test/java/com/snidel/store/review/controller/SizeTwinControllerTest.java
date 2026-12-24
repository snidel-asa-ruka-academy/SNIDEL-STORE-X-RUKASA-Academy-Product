package com.snidel.store.review.controller;

import com.snidel.store.review.domain.FitFeedback;
import com.snidel.store.review.dto.response.SizeTwinResponse;
import com.snidel.store.review.service.SizeTwinService;
import com.snidel.store.shared.config.SecurityConfig;
import com.snidel.store.shared.exception.GlobalExceptionHandler;
import com.snidel.store.shared.exception.NotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = SizeTwinController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = {
        "app.cors.allowed-origins=http://localhost:5173",
        "app.firebase.project-id=snidel-store-test",
        "app.firebase.jwk-set-uri=https://example.com/jwks"
})
class SizeTwinControllerTest {

    private static final String SLUG = "blush-shaggy-cardigan-slip";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SizeTwinService sizeTwinService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private static SizeTwinResponse sampleResponse() {
        Map<String, Long> sizeCounts = new LinkedHashMap<>();
        sizeCounts.put("XS", 0L);
        sizeCounts.put("S", 4L);
        sizeCounts.put("M", 2L);
        sizeCounts.put("L", 0L);
        return new SizeTwinResponse(
                SLUG,
                158,
                48,
                4,
                5,
                6,
                9,
                "S",
                67,
                "REVIEWS",
                new SizeTwinResponse.FitBreakdown(1, 4, 1),
                sizeCounts,
                List.of(new SizeTwinResponse.Twin(
                        "Minh Anh", 157, 47, "S", FitFeedback.TRUE_TO_SIZE, 5, "Vừa vặn")),
                new SizeTwinResponse.HemGuide("DRESS", "Qua gối nhẹ (~10 cm dưới gối)", 72)
        );
    }

    @Test
    void sizeTwin_withoutToken_returns200() throws Exception {
        when(sizeTwinService.getSizeTwin(SLUG, 158, 48)).thenReturn(sampleResponse());

        mockMvc.perform(get("/api/v1/products/{slug}/size-twin", SLUG)
                        .param("heightCm", "158")
                        .param("weightKg", "48"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productSlug").value(SLUG))
                .andExpect(jsonPath("$.matchedCount").value(6))
                .andExpect(jsonPath("$.recommendedSize").value("S"))
                .andExpect(jsonPath("$.confidenceSource").value("REVIEWS"))
                .andExpect(jsonPath("$.sizeCounts.S").value(4))
                .andExpect(jsonPath("$.twins[0].reviewerName").value("Minh Anh"))
                .andExpect(jsonPath("$.hemGuide.garmentType").value("DRESS"))
                .andExpect(jsonPath("$.hemGuide.relativePositionPct").value(72));
    }

    @Test
    void sizeTwin_heightOutOfRange_returns400ProblemDetail() throws Exception {
        mockMvc.perform(get("/api/v1/products/{slug}/size-twin", SLUG)
                        .param("heightCm", "120")
                        .param("weightKg", "48"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_HEIGHT"))
                .andExpect(jsonPath("$.field").value("heightCm"));
        verifyNoInteractions(sizeTwinService);
    }

    @Test
    void sizeTwin_weightOutOfRange_returns400ProblemDetail() throws Exception {
        mockMvc.perform(get("/api/v1/products/{slug}/size-twin", SLUG)
                        .param("heightCm", "158")
                        .param("weightKg", "200"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_WEIGHT"))
                .andExpect(jsonPath("$.field").value("weightKg"));
        verifyNoInteractions(sizeTwinService);
    }

    @Test
    void sizeTwin_unknownProduct_returns404() throws Exception {
        when(sizeTwinService.getSizeTwin("missing-slug", 158, 48))
                .thenThrow(new NotFoundException("PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm."));

        mockMvc.perform(get("/api/v1/products/{slug}/size-twin", "missing-slug")
                        .param("heightCm", "158")
                        .param("weightKg", "48"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRODUCT_NOT_FOUND"));
    }

    @Test
    void sizeTwin_boundaryValues_areAccepted() throws Exception {
        when(sizeTwinService.getSizeTwin(SLUG, 135, 35)).thenReturn(sampleResponse());
        when(sizeTwinService.getSizeTwin(SLUG, 195, 110)).thenReturn(sampleResponse());

        mockMvc.perform(get("/api/v1/products/{slug}/size-twin", SLUG)
                        .param("heightCm", "135")
                        .param("weightKg", "35"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/products/{slug}/size-twin", SLUG)
                        .param("heightCm", "195")
                        .param("weightKg", "110"))
                .andExpect(status().isOk());
    }
}
