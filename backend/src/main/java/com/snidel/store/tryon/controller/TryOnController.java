package com.snidel.store.tryon.controller;

import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.tryon.dto.response.TryOnResponse;
import com.snidel.store.tryon.service.TryOnRateLimiter;
import com.snidel.store.tryon.service.TryOnService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Locale;
import java.util.Set;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class TryOnController {

    static final long MAX_IMAGE_BYTES = 5L * 1024 * 1024;

    private static final Set<String> ALLOWED_IMAGE_CONTENT_TYPES = Set.of(
            "image/jpeg",
            "image/jpg",
            "image/png",
            "image/webp"
    );
    private static final Set<String> ALLOWED_EDITION_CODES = Set.of("1023", "1201");

    private final TryOnService tryOnService;
    private final TryOnRateLimiter rateLimiter;

    @PostMapping(value = "/try-on", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public TryOnResponse generateTryOn(
            @RequestParam(value = "personImage", required = false) MultipartFile personImage,
            @RequestParam(value = "productSlug", required = false) String productSlug,
            @RequestParam(value = "editionCode", required = false) String editionCode,
            HttpServletRequest request
    ) throws IOException {
        rateLimiter.assertAllowed(clientIpKey(request));

        if (personImage == null || personImage.isEmpty()) {
            throw new BadRequestException("INVALID_IMAGE", "Vui lòng gửi kèm ảnh chân dung hợp lệ.", "personImage");
        }
        if (personImage.getSize() > MAX_IMAGE_BYTES) {
            throw new BadRequestException("IMAGE_TOO_LARGE", "File ảnh vượt quá giới hạn 5 MB.", "personImage");
        }

        String slug = productSlug == null ? null : productSlug.trim();
        if (slug == null || slug.isEmpty()) {
            throw new BadRequestException(
                    "INVALID_PRODUCT_SLUG",
                    "Vui lòng chọn sản phẩm để thử đồ.",
                    "productSlug"
            );
        }
        String normalizedEditionCode = normalizeEditionCode(editionCode);

        byte[] imageBytes = personImage.getBytes();
        String contentType = assertAllowedImageContentType(personImage.getContentType(), imageBytes);

        return tryOnService.generateTryOn(imageBytes, contentType, slug, normalizedEditionCode);
    }

    private static String clientIpKey(HttpServletRequest request) {
        String remote = request == null ? null : request.getRemoteAddr();
        return "ip:" + (remote == null || remote.isBlank() ? "unknown" : remote);
    }

    private static String normalizeEditionCode(String editionCode) {
        if (editionCode == null || editionCode.isBlank()) {
            return null;
        }
        String normalized = editionCode.trim();
        if (!ALLOWED_EDITION_CODES.contains(normalized)) {
            throw new BadRequestException(
                    "INVALID_EDITION_CODE",
                    "Mã edition không hợp lệ. Chỉ chấp nhận 1023 hoặc 1201.",
                    "editionCode"
            );
        }
        return normalized;
    }

    private static String assertAllowedImageContentType(String contentType, byte[] imageBytes) {
        if (contentType == null || contentType.isBlank()) {
            throw invalidImageType();
        }
        String baseType = contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        if (!ALLOWED_IMAGE_CONTENT_TYPES.contains(baseType)) {
            throw invalidImageType();
        }
        String detected = detectImageContentType(imageBytes);
        if (detected == null) {
            throw invalidImageType();
        }
        return detected;
    }

    private static BadRequestException invalidImageType() {
        return new BadRequestException(
                "INVALID_IMAGE_TYPE",
                "Định dạng ảnh không được hỗ trợ. Chỉ chấp nhận JPEG, PNG hoặc WEBP.",
                "personImage"
        );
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
