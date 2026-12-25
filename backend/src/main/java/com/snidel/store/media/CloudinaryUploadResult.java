package com.snidel.store.media;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
record CloudinaryUploadResult(
        @JsonProperty("secure_url") String secureUrl,
        @JsonProperty("public_id") String publicId
) {
}
