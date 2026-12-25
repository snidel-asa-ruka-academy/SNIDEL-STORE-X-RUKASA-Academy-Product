package com.snidel.store.aftersales.controller;

import com.snidel.store.aftersales.dto.request.CreateReturnRequest;
import com.snidel.store.aftersales.dto.response.ReturnRequestResponse;
import com.snidel.store.aftersales.service.ReturnEvidenceRateLimiter;
import com.snidel.store.aftersales.service.ReturnRequestService;
import com.snidel.store.media.CloudinaryMediaService;
import com.snidel.store.media.MediaUploadResponse;
import com.snidel.store.order.service.GuestOrderRateLimiter;
import com.snidel.store.shared.exception.BadRequestException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@RestController
@RequiredArgsConstructor
public class ReturnRequestController {

    private static final long MAX_EVIDENCE_IMAGE_BYTES = 5L * 1024 * 1024;
    private static final Set<String> ALLOWED_IMAGE_CONTENT_TYPES = Set.of(
            "image/jpeg",
            "image/jpg",
            "image/png",
            "image/webp"
    );

    private final ReturnRequestService returnRequestService;
    private final GuestOrderRateLimiter rateLimiter;
    private final ReturnEvidenceRateLimiter evidenceRateLimiter;
    private final CloudinaryMediaService cloudinaryMediaService;

    @PostMapping("/api/v1/returns")
    @ResponseStatus(HttpStatus.CREATED)
    public ReturnRequestResponse createReturn(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateReturnRequest request,
            HttpServletRequest httpRequest
    ) {
        rateLimiter.assertAllowed(clientIp(httpRequest));
        return returnRequestService.createReturn(request, jwt != null ? jwt.getSubject() : null);
    }

    @GetMapping("/api/v1/orders/{orderCode}/returns")
    public List<ReturnRequestResponse> listReturnsForOrder(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String orderCode,
            @RequestParam(required = false) String contactEmail,
            @RequestParam(required = false) String contactPhone
    ) {
        return returnRequestService.listReturnsForOrder(
                orderCode,
                contactEmail,
                contactPhone,
                jwt != null ? jwt.getSubject() : null);
    }

    @PostMapping(value = "/api/v1/returns/evidence/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public MediaUploadResponse uploadEvidence(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(value = "file", required = false) MultipartFile file,
            HttpServletRequest httpRequest
    ) throws IOException {
        String subject = jwt != null ? jwt.getSubject() : null;
        String clientKey = subject != null && !subject.isBlank()
                ? "user:" + subject
                : "ip:" + clientIp(httpRequest);
        evidenceRateLimiter.assertAllowed(clientKey);
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("INVALID_IMAGE", "Vui lòng gửi kèm file ảnh hợp lệ.", "file");
        }
        if (file.getSize() > MAX_EVIDENCE_IMAGE_BYTES) {
            throw new BadRequestException("IMAGE_TOO_LARGE", "File ảnh vượt quá giới hạn 5 MB.", "file");
        }
        String contentType = file.getContentType();
        String baseType = contentType == null || contentType.isBlank()
                ? ""
                : contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        if (!ALLOWED_IMAGE_CONTENT_TYPES.contains(baseType)) {
            throw new BadRequestException(
                    "INVALID_IMAGE_TYPE",
                    "Định dạng ảnh không được hỗ trợ. Chỉ chấp nhận JPEG, PNG hoặc WEBP.",
                    "file"
            );
        }
        return cloudinaryMediaService.upload(file.getBytes(), baseType);
    }

    private static String clientIp(HttpServletRequest request) {
        if (request == null) {
            return "unknown";
        }
        String remote = request.getRemoteAddr();
        return remote == null || remote.isBlank() ? "unknown" : remote;
    }
}
