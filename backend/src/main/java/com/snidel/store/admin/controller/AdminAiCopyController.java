package com.snidel.store.admin.controller;

import com.snidel.store.admin.dto.response.AdminAiCopyResponse;
import com.snidel.store.admin.service.AdminAiCopyRateLimiter;
import com.snidel.store.admin.service.AdminAiCopyService;
import com.snidel.store.shared.exception.BadRequestException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Locale;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/admin/catalog")
@PreAuthorize("hasAnyRole('ADMIN', 'MERCHANDISER')")
@RequiredArgsConstructor
public class AdminAiCopyController {

    static final long MAX_IMAGE_BYTES = 5L * 1024 * 1024;

    private static final Set<String> ALLOWED_IMAGE_CONTENT_TYPES = Set.of(
            "image/jpeg",
            "image/jpg",
            "image/png",
            "image/webp"
    );

    private final AdminAiCopyService adminAiCopyService;
    private final AdminAiCopyRateLimiter rateLimiter;

    @PostMapping(value = "/ai-copy", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public AdminAiCopyResponse generateCopy(
            @RequestParam(value = "image", required = false) MultipartFile image,
            @RequestParam(value = "productName", required = false) String productName,
            @RequestParam(value = "editionCode", required = false) String editionCode,
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest request
    ) throws IOException {
        rateLimiter.assertAllowed(rateLimitKey(jwt, request));

        if (image == null || image.isEmpty()) {
            throw new BadRequestException("INVALID_IMAGE", "Vui lòng gửi kèm file ảnh hợp lệ.", "image");
        }
        if (image.getSize() > MAX_IMAGE_BYTES) {
            throw new BadRequestException("IMAGE_TOO_LARGE", "File ảnh vượt quá giới hạn 5 MB.", "image");
        }
        byte[] imageBytes = image.getBytes();
        String contentType = assertAllowedImageContentType(image.getContentType(), imageBytes);

        return adminAiCopyService.generateCopy(imageBytes, contentType, productName, editionCode);
    }

    private static String rateLimitKey(Jwt jwt, HttpServletRequest request) {
        if (jwt != null && jwt.getSubject() != null && !jwt.getSubject().isBlank()) {
            return "user:" + jwt.getSubject().trim();
        }
        String remote = request == null ? null : request.getRemoteAddr();
        return "ip:" + (remote == null || remote.isBlank() ? "unknown" : remote);
    }

    private String assertAllowedImageContentType(String contentType, byte[] imageBytes) {
        if (contentType == null || contentType.isBlank()) {
            throw new BadRequestException(
                    "INVALID_IMAGE_TYPE",
                    "Định dạng ảnh không được hỗ trợ. Chỉ chấp nhận JPEG, PNG hoặc WEBP.",
                    "image"
            );
        }
        String baseType = contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        if (!ALLOWED_IMAGE_CONTENT_TYPES.contains(baseType)) {
            throw new BadRequestException(
                    "INVALID_IMAGE_TYPE",
                    "Định dạng ảnh không được hỗ trợ. Chỉ chấp nhận JPEG, PNG hoặc WEBP.",
                    "image"
            );
        }
        String detected = detectImageContentType(imageBytes);
        if (detected == null) {
            throw new BadRequestException(
                    "INVALID_IMAGE_TYPE",
                    "Định dạng ảnh không được hỗ trợ. Chỉ chấp nhận JPEG, PNG hoặc WEBP.",
                    "image"
            );
        }
        return detected;
    }

    private static String detectImageContentType(byte[] bytes) {
        if (bytes == null || bytes.length < 12) {
            return null;
        }
        if ((bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if ((bytes[0] & 0xFF) == 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G'
                && bytes[4] == 0x0D && bytes[5] == 0x0A && bytes[6] == 0x1A && bytes[7] == 0x0A) {
            return "image/png";
        }
        if (bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            return "image/webp";
        }
        return null;
    }
}
