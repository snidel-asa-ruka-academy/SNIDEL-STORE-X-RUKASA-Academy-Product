package com.snidel.store.tryon.controller;

import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.entity.Product;
import com.snidel.store.catalog.repository.ProductRepository;
import com.snidel.store.shared.config.SecurityConfig;
import com.snidel.store.shared.exception.GlobalExceptionHandler;
import com.snidel.store.shared.exception.ServiceUnavailableException;
import com.snidel.store.shared.exception.TooManyRequestsException;
import com.snidel.store.tryon.client.GeminiTryOnClient;
import com.snidel.store.tryon.service.TryOnRateLimiter;
import com.snidel.store.tryon.service.TryOnService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = TryOnController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class, TryOnService.class})
@TestPropertySource(properties = {
        "app.cors.allowed-origins=http://localhost:5173",
        "app.firebase.project-id=snidel-store-test",
        "app.firebase.jwk-set-uri=https://example.com/jwks"
})
class TryOnControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TryOnRateLimiter rateLimiter;

    @MockitoBean
    private ProductRepository productRepository;

    @MockitoBean
    private GeminiTryOnClient geminiTryOnClient;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private static MockMultipartFile validJpeg() {
        return new MockMultipartFile(
                "personImage", "person.jpg", "image/jpeg",
                new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0, 0, 0, 0, 0, 0, 0});
    }

    private static Product activeProduct() {
        Product product = Product.builder()
                .categoryId(1L)
                .name("Váy hoa nhí")
                .slug("vay-hoa-nhi")
                .editionCode("1023")
                .description("Váy liền hoa nhí dáng midi.")
                .stylingNote("Phối cùng blazer mỏng cho tinh thần Street × Formal.")
                .basePrice(BigDecimal.valueOf(2490000))
                .status(CatalogStatus.ACTIVE)
                .build();
        product.setId(5L);
        return product;
    }

    @Test
    void generateTryOn_withoutToken_returnsGeneratedImage() throws Exception {
        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull("vay-hoa-nhi", CatalogStatus.ACTIVE))
                .thenReturn(Optional.of(activeProduct()));
        when(geminiTryOnClient.isConfigured()).thenReturn(true);
        when(geminiTryOnClient.generate(any(), eq("image/jpeg"), eq("Váy hoa nhí"), eq("Váy liền hoa nhí dáng midi."), eq("1023")))
                .thenReturn(new GeminiTryOnClient.TryOnImageResult(
                        "data:image/png;base64,AAAA",
                        "Phối cùng blazer mỏng."
                ));

        mockMvc.perform(multipart("/api/v1/try-on")
                        .file(validJpeg())
                        .param("productSlug", "vay-hoa-nhi")
                        .param("editionCode", "1023"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("GENERATED"))
                .andExpect(jsonPath("$.resultImageDataUrl").value("data:image/png;base64,AAAA"))
                .andExpect(jsonPath("$.stylingCaption").value("Phối cùng blazer mỏng."))
                .andExpect(jsonPath("$.productName").value("Váy hoa nhí"))
                .andExpect(jsonPath("$.editionCode").value("1023"));

        verify(geminiTryOnClient).generate(any(), eq("image/jpeg"), eq("Váy hoa nhí"),
                eq("Váy liền hoa nhí dáng midi."), eq("1023"));
    }

    @Test
    void generateTryOn_clientFailure_returnsFallbackEditorialWithoutFakeImage() throws Exception {
        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull("vay-hoa-nhi", CatalogStatus.ACTIVE))
                .thenReturn(Optional.of(activeProduct()));
        when(geminiTryOnClient.isConfigured()).thenReturn(true);
        when(geminiTryOnClient.generate(any(), anyString(), anyString(), any(), any()))
                .thenThrow(new ServiceUnavailableException("TRYON_GENERATION_FAILED", "Không thể tạo ảnh thử đồ lúc này."));

        mockMvc.perform(multipart("/api/v1/try-on")
                        .file(validJpeg())
                        .param("productSlug", "vay-hoa-nhi"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FALLBACK_EDITORIAL"))
                .andExpect(jsonPath("$.resultImageDataUrl").doesNotExist())
                .andExpect(jsonPath("$.stylingCaption").value("Phối cùng blazer mỏng cho tinh thần Street × Formal."))
                .andExpect(jsonPath("$.productName").value("Váy hoa nhí"))
                .andExpect(jsonPath("$.editionCode").value("1023"));
    }

    @Test
    void generateTryOn_missingOrInvalidParams_returns400() throws Exception {
        mockMvc.perform(multipart("/api/v1/try-on")
                        .param("productSlug", "vay-hoa-nhi"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_IMAGE"));

        mockMvc.perform(multipart("/api/v1/try-on")
                        .file(validJpeg()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PRODUCT_SLUG"));

        mockMvc.perform(multipart("/api/v1/try-on")
                        .file(validJpeg())
                        .param("productSlug", "vay-hoa-nhi")
                        .param("editionCode", "9999"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_EDITION_CODE"));

        byte[] oversized = new byte[5 * 1024 * 1024 + 1];
        oversized[0] = (byte) 0xFF;
        oversized[1] = (byte) 0xD8;
        oversized[2] = (byte) 0xFF;
        MockMultipartFile huge = new MockMultipartFile("personImage", "big.jpg", "image/jpeg", oversized);
        mockMvc.perform(multipart("/api/v1/try-on")
                        .file(huge)
                        .param("productSlug", "vay-hoa-nhi"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IMAGE_TOO_LARGE"));

        verifyNoInteractions(productRepository, geminiTryOnClient);
    }

    @Test
    void generateTryOn_invalidMagicBytes_returns400() throws Exception {
        MockMultipartFile gif = new MockMultipartFile(
                "personImage", "person.gif", "image/gif",
                new byte[]{'G', 'I', 'F', '8', '9', 'a', 0, 0, 0, 0, 0, 0});
        mockMvc.perform(multipart("/api/v1/try-on")
                        .file(gif)
                        .param("productSlug", "vay-hoa-nhi"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_IMAGE_TYPE"));

        MockMultipartFile fakeJpeg = new MockMultipartFile(
                "personImage", "person.jpg", "image/jpeg",
                "not-an-image".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/v1/try-on")
                        .file(fakeJpeg)
                        .param("productSlug", "vay-hoa-nhi"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_IMAGE_TYPE"));

        verifyNoInteractions(productRepository, geminiTryOnClient);
    }

    @Test
    void generateTryOn_unknownProduct_returns404() throws Exception {
        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull("khong-ton-tai", CatalogStatus.ACTIVE))
                .thenReturn(Optional.empty());

        mockMvc.perform(multipart("/api/v1/try-on")
                        .file(validJpeg())
                        .param("productSlug", "khong-ton-tai"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRODUCT_NOT_FOUND"));
    }

    @Test
    void generateTryOn_geminiKeyMissing_returns503TryOnNotConfigured() throws Exception {
        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull("vay-hoa-nhi", CatalogStatus.ACTIVE))
                .thenReturn(Optional.of(activeProduct()));
        when(geminiTryOnClient.isConfigured()).thenReturn(false);

        mockMvc.perform(multipart("/api/v1/try-on")
                        .file(validJpeg())
                        .param("productSlug", "vay-hoa-nhi"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("TRYON_NOT_CONFIGURED"))
                .andExpect(jsonPath("$.detail").value(
                        "Tính năng thử đồ ảo chưa được cấu hình. Vui lòng cấu hình GEMINI_API_KEY."));
        verify(geminiTryOnClient, never()).generate(any(), anyString(), anyString(), any(), any());
    }

    @Test
    void generateTryOn_rateLimited_returns429WithRetryAfter() throws Exception {
        doThrow(new TooManyRequestsException(42L, "Quá nhiều yêu cầu."))
                .when(rateLimiter).assertAllowed(anyString());

        mockMvc.perform(multipart("/api/v1/try-on")
                        .file(validJpeg())
                        .param("productSlug", "vay-hoa-nhi"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "42"))
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
        verifyNoInteractions(productRepository, geminiTryOnClient);
    }
}
