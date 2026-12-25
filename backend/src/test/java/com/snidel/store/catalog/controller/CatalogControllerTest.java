package com.snidel.store.catalog.controller;

import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.domain.EditLabel;
import com.snidel.store.catalog.dto.response.CategoryResponse;
import com.snidel.store.catalog.dto.response.ProductDetailResponse;
import com.snidel.store.catalog.dto.response.ProductImageResponse;
import com.snidel.store.catalog.dto.response.ProductSummaryResponse;
import com.snidel.store.catalog.dto.response.ProductVariantResponse;
import com.snidel.store.catalog.service.CatalogService;
import com.snidel.store.shared.config.SecurityConfig;
import com.snidel.store.shared.dto.PageMeta;
import com.snidel.store.shared.dto.PageResponse;
import com.snidel.store.shared.exception.BadRequestException;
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

import java.math.BigDecimal;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = CatalogController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = {
        "app.cors.allowed-origins=http://localhost:5173",
        "app.firebase.project-id=snidel-asa-ruka-store-f5174",
        "app.firebase.jwk-set-uri=https://example.com/jwks"
})
class CatalogControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CatalogService catalogService;
    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void listPublicCategories_withoutToken_returns200() throws Exception {
        when(catalogService.listPublicCategories()).thenReturn(List.of(
                new CategoryResponse(1L, "Áo khoác", "outerwear", null, 1, CatalogStatus.ACTIVE)
        ));

        mockMvc.perform(get("/api/v1/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].slug").value("outerwear"));
    }

    @Test
    void listPublicProducts_withFilters_returns200() throws Exception {
        PageResponse<ProductSummaryResponse> page = new PageResponse<>(
                List.of(new ProductSummaryResponse(
                        1L, "Napoleon & Gobelin Duo Jacket", "napoleon-gobelin-duo",
                        "Áo khoác & Blazer", "1023", EditLabel.DUO_EDIT,
                        BigDecimal.valueOf(3490000), "https://cdn/1.jpg", true, CatalogStatus.ACTIVE
                )),
                new PageMeta(0, 12, 1, 1, false)
        );
        when(catalogService.listPublicProducts(any(), any(), any(), any(), any(), any(), any(), anyInt(), anyInt(), any()))
                .thenReturn(page);

        mockMvc.perform(get("/api/v1/products")
                        .param("editionCode", "1023")
                        .param("editLabel", "DUO_EDIT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].slug").value("napoleon-gobelin-duo"))
                .andExpect(jsonPath("$.items[0].basePrice").value(3490000))
                .andExpect(jsonPath("$.meta.totalElements").value(1));
    }

    @Test
    void listPublicProducts_withVariantSize_passesParamToService() throws Exception {
        PageResponse<ProductSummaryResponse> page = new PageResponse<>(List.of(), new PageMeta(0, 12, 0, 0, false));
        when(catalogService.listPublicProducts(any(), any(), any(), any(), any(), any(), any(), anyInt(), anyInt(), any()))
                .thenReturn(page);

        mockMvc.perform(get("/api/v1/products").param("variantSize", "S"))
                .andExpect(status().isOk());

        verify(catalogService).listPublicProducts(
                any(), any(), any(), any(), any(), any(), eq("S"), anyInt(), anyInt(), any()
        );
    }

    @Test
    void listPublicProducts_invalidPriceRange_returns400ProblemDetail() throws Exception {
        when(catalogService.listPublicProducts(any(), any(), any(), any(), any(), any(), any(), anyInt(), anyInt(), any()))
                .thenThrow(new BadRequestException("INVALID_PRICE_RANGE", "Giá tối đa phải lớn hơn hoặc bằng giá tối thiểu.", "maxPrice"));

        mockMvc.perform(get("/api/v1/products")
                        .param("minPrice", "5000000")
                        .param("maxPrice", "1000000"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PRICE_RANGE"))
                .andExpect(jsonPath("$.field").value("maxPrice"));
    }

    @Test
    void getPublicProductBySlug_found_returns200_andMissing_returns404() throws Exception {
        ProductDetailResponse detail = new ProductDetailResponse(
                1L, "Napoleon & Gobelin Duo Jacket", "napoleon-gobelin-duo",
                new CategoryResponse(1L, "Áo khoác", "outerwear", null, 1, CatalogStatus.ACTIVE),
                "1023", EditLabel.DUO_EDIT, "Desc", "Note", BigDecimal.valueOf(3490000),
                CatalogStatus.ACTIVE,
                List.of(new ProductVariantResponse(
                        10L, "SN-1023-NGJ-IVR-F", "Ivory", "#FAF7F2", "FREE",
                        BigDecimal.valueOf(3490000), BigDecimal.valueOf(3890000), 12, CatalogStatus.ACTIVE
                )),
                List.of(new ProductImageResponse(
                        20L, "Ivory", "https://cdn/1.jpg", "Alt", true, 1
                ))
        );
        when(catalogService.getPublicProductBySlug("napoleon-gobelin-duo")).thenReturn(detail);
        when(catalogService.getPublicProductBySlug("not-found"))
                .thenThrow(new NotFoundException("PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm."));

        mockMvc.perform(get("/api/v1/products/napoleon-gobelin-duo"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.variants[0].compareAtPrice").value(3890000));

        mockMvc.perform(get("/api/v1/products/not-found"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRODUCT_NOT_FOUND"));
    }
}
