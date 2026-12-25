package com.snidel.store.admin.service;

import com.snidel.store.admin.dto.response.AdminAiCopyResponse;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.ServiceUnavailableException;
import com.snidel.store.voice.client.GeminiLlmClient;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Set;

@Service
@RequiredArgsConstructor
public class AdminAiCopyService {

    private static final int MAX_PRODUCT_NAME_LENGTH = 120;
    private static final Set<String> ALLOWED_EDITION_CODES = Set.of("1023", "1201");

    private final GeminiLlmClient geminiLlmClient;

    public AdminAiCopyResponse generateCopy(
            byte[] imageBytes,
            String imageContentType,
            String productName,
            String editionCode
    ) {
        String normalizedProductName = normalizeProductName(productName);
        String normalizedEditionCode = normalizeEditionCode(editionCode);
        if (!geminiLlmClient.isConfigured()) {
            throw new ServiceUnavailableException(
                    "AI_COPY_NOT_CONFIGURED",
                    "Tính năng gợi ý mô tả sản phẩm bằng AI chưa được cấu hình. Vui lòng cấu hình GEMINI_API_KEY."
            );
        }
        GeminiLlmClient.ProductCopyResult result = geminiLlmClient.generateProductCopyFromImage(
                imageBytes, imageContentType, normalizedProductName, normalizedEditionCode);
        return new AdminAiCopyResponse(
                result.description(),
                result.stylingNote(),
                result.altText(),
                result.detectedMaterial()
        );
    }

    private static String normalizeProductName(String productName) {
        if (productName == null || productName.isBlank()) {
            return null;
        }
        String trimmed = productName.trim();
        return trimmed.length() > MAX_PRODUCT_NAME_LENGTH
                ? trimmed.substring(0, MAX_PRODUCT_NAME_LENGTH)
                : trimmed;
    }

    private static String normalizeEditionCode(String editionCode) {
        if (editionCode == null || editionCode.isBlank()) {
            return null;
        }
        String trimmed = editionCode.trim();
        if (!ALLOWED_EDITION_CODES.contains(trimmed)) {
            throw new BadRequestException(
                    "INVALID_EDITION_CODE",
                    "Mã edition không hợp lệ. Chỉ chấp nhận 1023 hoặc 1201.",
                    "editionCode"
            );
        }
        return trimmed;
    }
}
