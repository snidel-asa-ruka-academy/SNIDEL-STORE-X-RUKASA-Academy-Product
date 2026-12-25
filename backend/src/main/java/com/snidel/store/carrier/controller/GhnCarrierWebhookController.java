package com.snidel.store.carrier.controller;

import com.snidel.store.carrier.service.CarrierDispatchService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/webhooks/carriers")
@RequiredArgsConstructor
public class GhnCarrierWebhookController {

    private final CarrierDispatchService carrierDispatchService;
    private final JsonMapper jsonMapper;

    @PostMapping("/ghn")
    public Map<String, Object> handleGhnWebhook(
            @RequestHeader(value = "X-GHN-Signature", required = false) String signature,
            @RequestHeader(value = "X-Webhook-Secret", required = false) String secretHeader,
            @RequestBody String rawBody
    ) {
        String providedSecret = (signature != null && !signature.isBlank()) ? signature : secretHeader;
        String trackingCode = null;
        String status = null;
        try {
            JsonNode node = jsonMapper.readTree(rawBody);
            trackingCode = textOrNull(node, "OrderCode");
            if (trackingCode == null) trackingCode = textOrNull(node, "trackingCode");
            status = textOrNull(node, "Status");
            if (status == null) status = textOrNull(node, "status");
        } catch (Exception ignored) {
            // Keep rawBody in audit log even if malformed.
        }
        return carrierDispatchService.processGhnWebhook(providedSecret, trackingCode, status, rawBody);
    }

    private static String textOrNull(JsonNode node, String field) {
        if (node == null || !node.hasNonNull(field)) {
            return null;
        }
        String text = node.get(field).asString();
        return text == null || text.isBlank() ? null : text.trim();
    }
}
