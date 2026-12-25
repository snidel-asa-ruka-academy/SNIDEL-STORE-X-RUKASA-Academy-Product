package com.snidel.store.media;

public record MediaUploadResponse(
        String imageUrl,
        String publicId
) {
}
