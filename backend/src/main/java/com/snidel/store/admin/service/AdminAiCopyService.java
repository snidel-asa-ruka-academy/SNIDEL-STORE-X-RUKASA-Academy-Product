package com.snidel.store.admin.service;

import com.snidel.store.admin.dto.response.AdminAiCopyResponse;
import com.snidel.store.shared.exception.ServiceUnavailableException;
import com.snidel.store.voice.client.GeminiLlmClient;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AdminAiCopyService {

    private final GeminiLlmClient geminiLlmClient;

    public AdminAiCopyResponse generateCopy(
            byte[] imageBytes,
            String imageContentType,
            String productName,
            String editionCode
    ) {
        if (!geminiLlmClient.isConfigured()) {
            throw new ServiceUnavailableException(
                    "AI_COPY_NOT_CONFIGURED",
                    "Tính năng gợi ý mô tả sản phẩm bằng AI chưa được cấu hình. Vui lòng cấu hình GEMINI_API_KEY."
            );
        }
        GeminiLlmClient.ProductCopyResult result = geminiLlmClient.generateProductCopyFromImage(
                imageBytes, imageContentType, productName, editionCode);
        return new AdminAiCopyResponse(
                result.description(),
                result.stylingNote(),
                result.altText(),
                result.detectedMaterial()
        );
    }
}
