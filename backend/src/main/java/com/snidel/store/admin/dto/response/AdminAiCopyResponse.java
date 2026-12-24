package com.snidel.store.admin.dto.response;

public record AdminAiCopyResponse(
        String description,
        String stylingNote,
        String altText,
        String detectedMaterial
) {
}
