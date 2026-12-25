package com.snidel.store.admin.controller;

import com.snidel.store.admin.service.AdminAiCopyRateLimiter;
import com.snidel.store.admin.service.AdminAiCopyService;
import com.snidel.store.shared.config.SecurityConfig;
import com.snidel.store.shared.exception.GlobalExceptionHandler;
import com.snidel.store.shared.exception.TooManyRequestsException;
import com.snidel.store.voice.client.GeminiLlmClient;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AdminAiCopyController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class, AdminAiCopyService.class})
@TestPropertySource(properties = {
        "app.cors.allowed-origins=http://localhost:5173",
        "app.firebase.project-id=snidel-store-test",
        "app.firebase.jwk-set-uri=https://example.com/jwks"
})
class AiCopyControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private GeminiLlmClient geminiLlmClient;

    @MockitoBean
    private AdminAiCopyRateLimiter rateLimiter;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private static MockMultipartFile validJpeg() {
        return new MockMultipartFile(
                "image", "product.jpg", "image/jpeg",
                new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0, 0, 0, 0, 0, 0, 0});
    }

    @Test
    void aiCopy_asStaff_returns200StructuredCopy() throws Exception {
        when(geminiLlmClient.isConfigured()).thenReturn(true);
        when(geminiLlmClient.generateProductCopyFromImage(any(), eq("image/jpeg"), eq("Váy hoa nhí"), eq("1023")))
                .thenReturn(new GeminiLlmClient.ProductCopyResult(
                        "Váy liền hoa nhí dáng midi phóng khoáng.",
                        "Phối cùng blazer mỏng cho tinh thần Street × Formal.",
                        "Váy liền họa tiết hoa nhí màu kem dáng midi.",
                        "Lụa / Voan"
                ));

        mockMvc.perform(multipart("/api/v1/admin/catalog/ai-copy")
                        .file(validJpeg())
                        .param("productName", "Váy hoa nhí")
                        .param("editionCode", "1023")
                        .with(jwt().jwt(j -> j.subject("staff-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("Váy liền hoa nhí dáng midi phóng khoáng."))
                .andExpect(jsonPath("$.stylingNote").value("Phối cùng blazer mỏng cho tinh thần Street × Formal."))
                .andExpect(jsonPath("$.altText").value("Váy liền họa tiết hoa nhí màu kem dáng midi."))
                .andExpect(jsonPath("$.detectedMaterial").value("Lụa / Voan"));
    }

    @Test
    void aiCopy_geminiKeyMissing_returns503AiCopyNotConfigured() throws Exception {
        when(geminiLlmClient.isConfigured()).thenReturn(false);

        mockMvc.perform(multipart("/api/v1/admin/catalog/ai-copy")
                        .file(validJpeg())
                        .with(jwt().jwt(j -> j.subject("staff-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("AI_COPY_NOT_CONFIGURED"));
    }

    @Test
    void aiCopy_invalidMimeAndMagicBytes_returns400() throws Exception {
        MockMultipartFile gif = new MockMultipartFile(
                "image", "product.gif", "image/gif",
                new byte[]{'G', 'I', 'F', '8', '9', 'a', 0, 0, 0, 0, 0, 0});
        mockMvc.perform(multipart("/api/v1/admin/catalog/ai-copy")
                        .file(gif)
                        .with(jwt().jwt(j -> j.subject("staff-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_IMAGE_TYPE"));

        MockMultipartFile fakeJpeg = new MockMultipartFile(
                "image", "product.jpg", "image/jpeg",
                "not-an-image".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/v1/admin/catalog/ai-copy")
                        .file(fakeJpeg)
                        .with(jwt().jwt(j -> j.subject("staff-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_IMAGE_TYPE"));

        verifyNoInteractions(geminiLlmClient);
    }

    @Test
    void aiCopy_missingOrOversizedImage_returns400() throws Exception {
        mockMvc.perform(multipart("/api/v1/admin/catalog/ai-copy")
                        .with(jwt().jwt(j -> j.subject("staff-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_IMAGE"));

        byte[] oversized = new byte[5 * 1024 * 1024 + 1];
        oversized[0] = (byte) 0xFF;
        oversized[1] = (byte) 0xD8;
        oversized[2] = (byte) 0xFF;
        MockMultipartFile huge = new MockMultipartFile("image", "big.jpg", "image/jpeg", oversized);
        mockMvc.perform(multipart("/api/v1/admin/catalog/ai-copy")
                        .file(huge)
                        .with(jwt().jwt(j -> j.subject("staff-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IMAGE_TOO_LARGE"));
    }

    @Test
    void aiCopy_rateLimited_returns429WithRetryAfter() throws Exception {
        doThrow(new TooManyRequestsException(42L, "Quá nhiều yêu cầu."))
                .when(rateLimiter).assertAllowed(anyString());

        mockMvc.perform(multipart("/api/v1/admin/catalog/ai-copy")
                        .file(validJpeg())
                        .with(jwt().jwt(j -> j.subject("staff-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "42"))
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
    }

    @Test
    void aiCopy_asStaff_returns403() throws Exception {
        mockMvc.perform(multipart("/api/v1/admin/catalog/ai-copy")
                        .file(validJpeg())
                        .with(jwt().jwt(j -> j.subject("staff-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_STAFF"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        verifyNoInteractions(geminiLlmClient);
    }

    @Test
    void aiCopy_invalidEditionCode_returns400() throws Exception {
        mockMvc.perform(multipart("/api/v1/admin/catalog/ai-copy")
                        .file(validJpeg())
                        .param("productName", "Váy hoa nhí")
                        .param("editionCode", "9999")
                        .with(jwt().jwt(j -> j.subject("admin-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_EDITION_CODE"));
        verifyNoInteractions(geminiLlmClient);
    }

    @Test
    void aiCopy_authEnforced() throws Exception {
        mockMvc.perform(multipart("/api/v1/admin/catalog/ai-copy").file(validJpeg()))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(multipart("/api/v1/admin/catalog/ai-copy")
                        .file(validJpeg())
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        verifyNoInteractions(geminiLlmClient);
    }
}
