package com.snidel.store.catalog.controller;

import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.dto.response.ProductSummaryResponse;
import com.snidel.store.catalog.dto.response.VibeSearchResponse;
import com.snidel.store.catalog.service.VibeSearchService;
import com.snidel.store.shared.config.SecurityConfig;
import com.snidel.store.shared.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = VibeSearchController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = {
        "app.cors.allowed-origins=http://localhost:5173",
        "app.firebase.project-id=snidel-asa-ruka-store-f5174",
        "app.firebase.jwk-set-uri=https://example.com/jwks"
})
class VibeSearchControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private VibeSearchService vibeSearchService;
    @MockitoBean
    private JwtDecoder jwtDecoder;

    private static VibeSearchResponse sampleResponse(String query) {
        return new VibeSearchResponse(
                query,
                "KEYWORD_FALLBACK",
                "Gợi ý Giữ ấm nhẹ cho \"" + query + "\".",
                List.of(new VibeSearchResponse.Item(
                        new ProductSummaryResponse(
                                1L, "Cardigan len dạ", "cardigan-len", "Áo khoác", "1023", null,
                                BigDecimal.valueOf(2490000), "https://cdn/1.jpg", true, CatalogStatus.ACTIVE
                        ),
                        92,
                        "Hợp vibe Giữ ấm nhẹ nhờ chất liệu/dáng cardigan, len.",
                        List.of("Giữ ấm nhẹ")
                ))
        );
    }

    @Test
    void search_validQuery_returns200WithItems() throws Exception {
        when(vibeSearchService.search("Đà Lạt trời lạnh", 6))
                .thenReturn(sampleResponse("Đà Lạt trời lạnh"));

        mockMvc.perform(get("/api/v1/products/vibe-search")
                        .param("q", "Đà Lạt trời lạnh"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.query").value("Đà Lạt trời lạnh"))
                .andExpect(jsonPath("$.mode").value("KEYWORD_FALLBACK"))
                .andExpect(jsonPath("$.summary").isNotEmpty())
                .andExpect(jsonPath("$.items[0].product.slug").value("cardigan-len"))
                .andExpect(jsonPath("$.items[0].matchScore").value(92))
                .andExpect(jsonPath("$.items[0].matchReason").isNotEmpty())
                .andExpect(jsonPath("$.items[0].vibeTags[0]").value("Giữ ấm nhẹ"));
    }

    @Test
    void search_blankQuery_returns400() throws Exception {
        mockMvc.perform(get("/api/v1/products/vibe-search")
                        .param("q", "   "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VIBE_QUERY_REQUIRED"))
                .andExpect(jsonPath("$.field").value("q"));

        mockMvc.perform(get("/api/v1/products/vibe-search"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VIBE_QUERY_REQUIRED"));

        verifyNoInteractions(vibeSearchService);
    }

    @Test
    void search_queryTooLong_returns400() throws Exception {
        String longQuery = "a".repeat(241);

        mockMvc.perform(get("/api/v1/products/vibe-search")
                        .param("q", longQuery))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VIBE_QUERY_TOO_LONG"))
                .andExpect(jsonPath("$.field").value("q"));

        verifyNoInteractions(vibeSearchService);
    }

    @Test
    void search_customLimit_passedToService() throws Exception {
        when(vibeSearchService.search("tiệc tối sang trọng", 12))
                .thenReturn(sampleResponse("tiệc tối sang trọng"));

        mockMvc.perform(get("/api/v1/products/vibe-search")
                        .param("q", "tiệc tối sang trọng")
                        .param("limit", "12"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].product.slug").value("cardigan-len"));

        verify(vibeSearchService).search("tiệc tối sang trọng", 12);
    }
}
