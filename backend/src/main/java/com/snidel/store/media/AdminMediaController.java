package com.snidel.store.media;

import com.snidel.store.shared.exception.BadRequestException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Locale;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/admin/media")
@PreAuthorize("hasAnyRole('ADMIN', 'MERCHANDISER')")
@RequiredArgsConstructor
public class AdminMediaController {

    private static final Set<String> ALLOWED_IMAGE_CONTENT_TYPES = Set.of(
            "image/jpeg",
            "image/jpg",
            "image/png",
            "image/webp"
    );

    private final CloudinaryMediaService cloudinaryMediaService;

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public MediaUploadResponse upload(
            @RequestParam(value = "file", required = false) MultipartFile file
    ) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("INVALID_IMAGE", "Vui lòng gửi kèm file ảnh hợp lệ.", "image");
        }
        if (file.getSize() > CloudinaryMediaService.MAX_IMAGE_BYTES) {
            throw new BadRequestException("IMAGE_TOO_LARGE", "File ảnh vượt quá giới hạn 5 MB.", "image");
        }
        String contentType = file.getContentType();
        String baseType = contentType == null || contentType.isBlank()
                ? ""
                : contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        if (!ALLOWED_IMAGE_CONTENT_TYPES.contains(baseType)) {
            throw new BadRequestException(
                    "INVALID_IMAGE_TYPE",
                    "Định dạng ảnh không được hỗ trợ. Chỉ chấp nhận JPEG, PNG hoặc WEBP.",
                    "image"
            );
        }
        byte[] imageBytes = file.getBytes();
        if (CloudinaryMediaService.detectImageContentType(imageBytes) == null) {
            throw new BadRequestException(
                    "INVALID_IMAGE_TYPE",
                    "Định dạng ảnh không được hỗ trợ. Chỉ chấp nhận JPEG, PNG hoặc WEBP.",
                    "image"
            );
        }
        return cloudinaryMediaService.upload(imageBytes, baseType);
    }
}
