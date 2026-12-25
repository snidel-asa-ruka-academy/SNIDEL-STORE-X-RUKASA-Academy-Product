package com.snidel.store.tryon.dto.response;

public record TryOnResponse(
        String status,
        String resultImageDataUrl,
        String stylingCaption,
        String productName,
        String editionCode
) {
}
