package com.snidel.store.voice.controller;

import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.voice.config.VoiceProperties;
import com.snidel.store.voice.dto.VoiceChatRequest;
import com.snidel.store.voice.dto.VoiceComparisonCard;
import com.snidel.store.voice.dto.VoiceHistoryMessage;
import com.snidel.store.voice.dto.VoiceOutfitCard;
import com.snidel.store.voice.dto.VoiceProductCard;
import com.snidel.store.voice.dto.VoiceStatusResponse;
import com.snidel.store.voice.service.VoiceRateLimiter;
import com.snidel.store.voice.service.VoiceStylistService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Slf4j
@RestController
@RequestMapping("/api/v1/voice")
@RequiredArgsConstructor
public class VoiceController {

    static final long MAX_AUDIO_BYTES = 5L * 1024 * 1024;
    static final long MAX_IMAGE_BYTES = 5L * 1024 * 1024;

    private static final Set<String> ALLOWED_IMAGE_CONTENT_TYPES = Set.of(
            "image/jpeg",
            "image/jpg",
            "image/png",
            "image/webp"
    );

    private static final Set<String> ALLOWED_AUDIO_CONTENT_TYPES = Set.of(
            "audio/webm",
            "audio/mpeg",
            "audio/mp3",
            "audio/mp4",
            "audio/m4a",
            "audio/x-m4a",
            "audio/ogg",
            "audio/wav",
            "audio/x-wav",
            "audio/flac",
            "application/octet-stream"
    );

    private final VoiceProperties properties;
    private final VoiceRateLimiter rateLimiter;
    private final VoiceStylistService stylistService;
    private final JsonMapper jsonMapper;

    @GetMapping("/status")
    public VoiceStatusResponse status() {
        boolean sttConfigured = properties.sttConfigured();
        boolean llmConfigured = properties.llmConfigured();
        boolean ttsConfigured = properties.ttsConfigured();
        String sttPrimary = properties.stt() != null && properties.stt().deepgramConfigured()
                ? "deepgram" : null;
        String sttFallback = properties.stt() != null && properties.stt().cloudflareConfigured()
                ? "cloudflare" : null;
        String llmName = llmConfigured ? "gemini" : null;
        String ttsName = ttsConfigured ? "elevenlabs" : null;
        return new VoiceStatusResponse(
                properties.enabled(),
                sttConfigured,
                llmConfigured,
                ttsConfigured,
                new VoiceStatusResponse.Providers(sttPrimary, sttFallback, llmName, ttsName)
        );
    }

    public record ImageStylistResponse(
            String replyText,
            List<VoiceProductCard> products,
            VoiceOutfitCard outfit,
            VoiceComparisonCard comparison
    ) {
        public ImageStylistResponse {
            products = products == null ? List.of() : List.copyOf(products);
        }
    }

    @PostMapping(value = "/image-stylist", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ImageStylistResponse imageStylist(
            @RequestParam(value = "image", required = false) MultipartFile image,
            @RequestParam(value = "question", required = false) String question,
            @RequestParam(value = "editionCode", required = false) String editionCode,
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest request
    ) throws IOException {
        rateLimiter.assertAllowed(clientIp(request));

        if (image == null || image.isEmpty()) {
            throw new BadRequestException("INVALID_IMAGE", "Vui lòng gửi kèm file ảnh hợp lệ.", "image");
        }
        if (image.getSize() > MAX_IMAGE_BYTES) {
            throw new BadRequestException("IMAGE_TOO_LARGE", "File ảnh vượt quá giới hạn 5 MB.", "image");
        }
        byte[] imageBytes = image.getBytes();
        String contentType = assertAllowedImageContentType(image.getContentType(), imageBytes);

        VoiceStylistService.VoiceTurnResult result = stylistService.processImage(
                imageBytes, contentType, question, editionCode, firebaseUid(jwt));
        return new ImageStylistResponse(result.replyText(), result.products(), result.outfit(), result.comparison());
    }

    @PostMapping(value = {"/stylist", "/voice-tts"}, consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<StreamingResponseBody> stylist(
            @RequestParam(value = "audio", required = false) MultipartFile audio,
            @RequestParam(value = "history", required = false) String historyJson,
            @RequestParam(value = "editionCode", required = false) String editionCode,
            @RequestParam(value = "recentSlugs", required = false) String recentSlugsJson,
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest request
    ) throws IOException {
        rateLimiter.assertAllowed(clientIp(request));

        if (audio == null || audio.isEmpty()) {
            throw new BadRequestException("INVALID_AUDIO", "Vui lòng gửi kèm file ghi âm hợp lệ.", "audio");
        }
        if (audio.getSize() > MAX_AUDIO_BYTES) {
            throw new BadRequestException("AUDIO_TOO_LARGE", "File ghi âm vượt quá giới hạn 5 MB.", "audio");
        }
        assertAllowedAudioContentType(audio.getContentType());

        List<VoiceHistoryMessage> history = parseHistory(historyJson);
        List<String> recentSlugs = parseRecentSlugs(recentSlugsJson);
        byte[] audioBytes = audio.getBytes();
        VoiceStylistService.VoiceTurnResult result = stylistService.processAudio(
                audioBytes, audio.getContentType(), history, editionCode, firebaseUid(jwt), recentSlugs);

        HttpHeaders headers = voiceHeaders(result);
        return ResponseEntity.ok().headers(headers).body(result.body());
    }

    @PostMapping(value = "/chat-tts", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<StreamingResponseBody> chatTts(
            @RequestBody(required = false) VoiceChatRequest chatRequest,
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest request
    ) throws IOException {
        rateLimiter.assertAllowed(clientIp(request));

        if (chatRequest == null || chatRequest.text() == null || chatRequest.text().isBlank()) {
            throw new BadRequestException("INVALID_TEXT", "Vui lòng nhập nội dung chat hợp lệ.", "text");
        }

        VoiceStylistService.VoiceTurnResult result = stylistService.processText(
                chatRequest.text().trim(), chatRequest.history(), chatRequest.editionCode(),
                firebaseUid(jwt), chatRequest.recentSlugs());

        HttpHeaders headers = voiceHeaders(result);
        return ResponseEntity.ok().headers(headers).body(result.body());
    }

    @PostMapping(value = "/chat-stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chatStream(
            @Valid @RequestBody VoiceChatRequest request,
            @RequestParam(value = "includeAudio", defaultValue = "true") boolean includeAudio,
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest httpRequest
    ) {
        rateLimiter.assertAllowed(clientIp(httpRequest));

        if (request == null || request.text() == null || request.text().isBlank()) {
            throw new BadRequestException("INVALID_TEXT", "Vui lòng nhập nội dung chat hợp lệ.", "text");
        }

        SseEmitter emitter = new SseEmitter(60_000L);
        stylistService.streamChat(
                request.text().trim(),
                request.history(),
                request.editionCode(),
                firebaseUid(jwt),
                request.recentSlugs(),
                includeAudio,
                emitter);
        return emitter;
    }

    private HttpHeaders voiceHeaders(VoiceStylistService.VoiceTurnResult result) throws IOException {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType("audio/mpeg"));
        headers.set("X-User-Text", encodeHeader(result.userText()));
        headers.set("X-Reply-Text", encodeHeader(result.replyText()));
        if (result.sttProvider() != null) {
            headers.set("X-Voice-STT-Provider", result.sttProvider());
        }
        if (result.products() != null && !result.products().isEmpty()) {
            headers.set("X-Voice-Products", encodeHeader(jsonMapper.writeValueAsString(result.products())));
        }
        if (result.outfit() != null) {
            headers.set("X-Voice-Outfit", encodeHeader(jsonMapper.writeValueAsString(result.outfit())));
        }
        if (result.comparison() != null) {
            headers.set("X-Voice-Comparison", encodeHeader(jsonMapper.writeValueAsString(result.comparison())));
        }
        if (result.action() != null) {
            headers.set("X-Voice-Action", encodeHeader(jsonMapper.writeValueAsString(result.action())));
        }
        return headers;
    }

    private List<String> parseRecentSlugs(String recentSlugsJson) {
        if (recentSlugsJson == null || recentSlugsJson.isBlank()) {
            return List.of();
        }
        try {
            String[] parsed = jsonMapper.readValue(recentSlugsJson, String[].class);
            if (parsed == null) {
                return List.of();
            }
            return VoiceChatRequest.sanitizeSlugs(List.of(parsed));
        } catch (RuntimeException ex) {
            throw new BadRequestException("INVALID_RECENT_SLUGS",
                    "Danh sách sản phẩm vừa xem không đúng định dạng JSON.", "recentSlugs");
        }
    }

    private static String firebaseUid(Jwt jwt) {
        return jwt == null ? null : jwt.getSubject();
    }

    private void assertAllowedAudioContentType(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            throw new BadRequestException(
                    "INVALID_AUDIO_TYPE",
                    "Định dạng file ghi âm không được hỗ trợ.",
                    "audio"
            );
        }
        String baseType = contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        if (!ALLOWED_AUDIO_CONTENT_TYPES.contains(baseType)) {
            throw new BadRequestException(
                    "INVALID_AUDIO_TYPE",
                    "Định dạng file ghi âm không được hỗ trợ.",
                    "audio"
            );
        }
    }

    private String assertAllowedImageContentType(String contentType, byte[] imageBytes) {
        if (contentType == null || contentType.isBlank()) {
            throw new BadRequestException(
                    "INVALID_IMAGE_TYPE",
                    "Định dạng ảnh không được hỗ trợ. Chỉ chấp nhận JPEG, PNG hoặc WEBP.",
                    "image"
            );
        }
        String baseType = contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        if (!ALLOWED_IMAGE_CONTENT_TYPES.contains(baseType)) {
            throw new BadRequestException(
                    "INVALID_IMAGE_TYPE",
                    "Định dạng ảnh không được hỗ trợ. Chỉ chấp nhận JPEG, PNG hoặc WEBP.",
                    "image"
            );
        }
        String detected = detectImageContentType(imageBytes);
        if (detected == null) {
            throw new BadRequestException(
                    "INVALID_IMAGE_TYPE",
                    "Định dạng ảnh không được hỗ trợ. Chỉ chấp nhận JPEG, PNG hoặc WEBP.",
                    "image"
            );
        }
        return detected;
    }

    private static String detectImageContentType(byte[] bytes) {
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

    private List<VoiceHistoryMessage> parseHistory(String historyJson) {
        if (historyJson == null || historyJson.isBlank()) {
            return List.of();
        }
        try {
            VoiceHistoryMessage[] parsed = jsonMapper.readValue(historyJson, VoiceHistoryMessage[].class);
            return parsed == null ? List.of() : List.of(parsed);
        } catch (RuntimeException ex) {
            throw new BadRequestException("INVALID_HISTORY",
                    "Lịch sử hội thoại không đúng định dạng JSON.", "history");
        }
    }

    static String clientIp(HttpServletRequest request) {
        if (request == null) {
            return "unknown";
        }
        String remote = request.getRemoteAddr();
        return remote == null || remote.isBlank() ? "unknown" : remote;
    }

    static String encodeHeader(String value) {
        if (value == null) {
            return "";
        }
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
