package com.snidel.store.media;

import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.ServiceUnavailableException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;

@Slf4j
@Service
public class CloudinaryMediaService {

    static final long MAX_IMAGE_BYTES = 5L * 1024 * 1024;

    private static final String CODE_NOT_CONFIGURED = "MEDIA_UPLOAD_NOT_CONFIGURED";
    private static final String MESSAGE_NOT_CONFIGURED = "Chưa cấu hình Cloudinary trên máy chủ.";
    private static final String MESSAGE_INVALID_IMAGE = "Định dạng ảnh không được hỗ trợ. Chỉ chấp nhận JPEG, PNG hoặc WEBP.";

    private final CloudinaryProperties properties;
    private final RestClient restClient;

    public CloudinaryMediaService(CloudinaryProperties properties, RestClient.Builder restClientBuilder) {
        this.properties = properties;
        this.restClient = restClientBuilder.build();
    }

    public MediaUploadResponse upload(byte[] imageBytes, String contentType) {
        if (!properties.isConfigured()) {
            throw new ServiceUnavailableException(CODE_NOT_CONFIGURED, MESSAGE_NOT_CONFIGURED);
        }
        String detected = detectImageContentType(imageBytes);
        if (detected == null) {
            throw new BadRequestException("INVALID_IMAGE_TYPE", MESSAGE_INVALID_IMAGE, "image");
        }
        long timestamp = Instant.now().getEpochSecond();
        String signature = sha1Hex("folder=" + properties.folder() + "&timestamp=" + timestamp + properties.apiSecret());

        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("file", new org.springframework.core.io.ByteArrayResource(imageBytes) {
            @Override
            public String getFilename() {
                return "upload." + detected.substring("image/".length());
            }
        });
        form.add("api_key", properties.apiKey());
        form.add("timestamp", String.valueOf(timestamp));
        form.add("folder", properties.folder());
        form.add("signature", signature);

        try {
            CloudinaryUploadResult result = restClient.post()
                    .uri("https://api.cloudinary.com/v1_1/{cloudName}/image/upload", properties.cloudName())
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(form)
                    .retrieve()
                    .body(CloudinaryUploadResult.class);
            if (result == null || result.secureUrl() == null || result.secureUrl().isBlank()) {
                throw new ServiceUnavailableException("MEDIA_UPLOAD_FAILED", "Không tải được ảnh lên Cloudinary.");
            }
            return new MediaUploadResponse(result.secureUrl(), result.publicId());
        } catch (RestClientResponseException ex) {
            log.warn("Cloudinary upload failed status={} body={}", ex.getStatusCode().value(), ex.getResponseBodyAsString());
            throw new ServiceUnavailableException("MEDIA_UPLOAD_FAILED", "Không tải được ảnh lên Cloudinary.");
        }
    }

    static String detectImageContentType(byte[] bytes) {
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

    static String sha1Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-1 unavailable", ex);
        }
    }
}
