package com.snidel.store.media;

import com.snidel.store.shared.config.SecurityConfig;
import com.snidel.store.shared.exception.GlobalExceptionHandler;
import com.snidel.store.shared.exception.ServiceUnavailableException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AdminMediaController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = {
        "app.cors.allowed-origins=http://localhost:5173",
        "app.firebase.project-id=snidel-store-test",
        "app.firebase.jwk-set-uri=https://example.com/jwks"
})
class AdminMediaControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CloudinaryMediaService cloudinaryMediaService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private static MockMultipartFile validJpeg() {
        return new MockMultipartFile(
                "file", "product.jpg", "image/jpeg",
                new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0, 0, 0, 0, 0, 0, 0});
    }

    @Test
    void upload_asAdmin_returns200WithImageUrl() throws Exception {
        when(cloudinaryMediaService.upload(any(), any()))
                .thenReturn(new MediaUploadResponse(
                        "https://res.cloudinary.com/demo/image/upload/v1/snidel-store/x.jpg",
                        "snidel-store/x"));

        mockMvc.perform(multipart("/api/v1/admin/media/upload").file(validJpeg())
                        .with(jwt().jwt(j -> j.subject("admin-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imageUrl").value("https://res.cloudinary.com/demo/image/upload/v1/snidel-store/x.jpg"))
                .andExpect(jsonPath("$.publicId").value("snidel-store/x"));
    }

    @Test
    void upload_notConfigured_returns503MediaUploadNotConfigured() throws Exception {
        when(cloudinaryMediaService.upload(any(), any()))
                .thenThrow(new ServiceUnavailableException("MEDIA_UPLOAD_NOT_CONFIGURED", "Chưa cấu hình Cloudinary trên máy chủ."));

        mockMvc.perform(multipart("/api/v1/admin/media/upload").file(validJpeg())
                        .with(jwt().jwt(j -> j.subject("admin-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("MEDIA_UPLOAD_NOT_CONFIGURED"));
    }

    @Test
    void upload_magicByteMismatch_returns400() throws Exception {
        MockMultipartFile fakeJpeg = new MockMultipartFile(
                "file", "product.jpg", "image/jpeg", "not-an-image!".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/api/v1/admin/media/upload").file(fakeJpeg)
                        .with(jwt().jwt(j -> j.subject("admin-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_IMAGE_TYPE"));
        verifyNoInteractions(cloudinaryMediaService);
    }

    @Test
    void upload_missingOrOversized_returns400() throws Exception {
        mockMvc.perform(multipart("/api/v1/admin/media/upload")
                        .with(jwt().jwt(j -> j.subject("admin-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_IMAGE"));

        byte[] oversized = new byte[5 * 1024 * 1024 + 1];
        oversized[0] = (byte) 0xFF;
        oversized[1] = (byte) 0xD8;
        oversized[2] = (byte) 0xFF;
        MockMultipartFile huge = new MockMultipartFile("file", "big.jpg", "image/jpeg", oversized);
        mockMvc.perform(multipart("/api/v1/admin/media/upload").file(huge)
                        .with(jwt().jwt(j -> j.subject("admin-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IMAGE_TOO_LARGE"));
    }

    @Test
    void upload_asStaff_returns403() throws Exception {
        mockMvc.perform(multipart("/api/v1/admin/media/upload").file(validJpeg())
                        .with(jwt().jwt(j -> j.subject("staff-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_STAFF"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        verifyNoInteractions(cloudinaryMediaService);
    }

    @Test
    void upload_unauthenticated_returns401() throws Exception {
        mockMvc.perform(multipart("/api/v1/admin/media/upload").file(validJpeg()))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(cloudinaryMediaService);
    }
}
