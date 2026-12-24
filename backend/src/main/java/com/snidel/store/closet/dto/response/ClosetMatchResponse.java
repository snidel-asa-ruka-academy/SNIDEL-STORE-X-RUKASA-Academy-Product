package com.snidel.store.closet.dto.response;

import java.util.List;

public record ClosetMatchResponse(
        String productSlug,
        String productName,
        List<ClosetMatchItem> matches
) {
}
