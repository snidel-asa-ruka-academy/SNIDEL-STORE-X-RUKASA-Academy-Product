package com.snidel.store.payment.strategy;

import com.snidel.store.shared.config.SePayProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;

@Slf4j
@Component
public class SePayOrderStatusClient {

    private final SePayProperties properties;
    private final RestClient restClient;
    private final JsonMapper jsonMapper;

    @Autowired
    public SePayOrderStatusClient(SePayProperties properties, JsonMapper jsonMapper) {
        this.properties = properties;
        this.jsonMapper = jsonMapper;
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(5));
        this.restClient = RestClient.builder().requestFactory(requestFactory).build();
    }

    public Optional<SePayOrderSnapshot> fetchOrderDetail(String orderCode) {
        if (orderCode == null || orderCode.isBlank()) {
            return Optional.empty();
        }
        String basicAuth = Base64.getEncoder().encodeToString(
                (properties.merchantId() + ":" + properties.secretKey()).getBytes(StandardCharsets.UTF_8));
        try {
            String body = restClient.get()
                    .uri(UriComponentsBuilder.fromUriString(properties.resolvedApiBaseUrl())
                            .path("/v1/order/detail/{orderCode}")
                            .buildAndExpand(orderCode)
                            .encode()
                            .toUri())
                    .header("Authorization", "Basic " + basicAuth)
                    .retrieve()
                    .body(String.class);
            if (body == null || body.isBlank()) {
                log.warn("SePay order status check failed orderCode={} status={}", orderCode, "empty body");
                return Optional.empty();
            }
            JsonNode root = jsonMapper.readTree(body);
            JsonNode data = root.path("data");
            if (data.isMissingNode() || data.isNull()) {
                log.warn("SePay order status check failed orderCode={} status={}", orderCode, "missing data");
                return Optional.empty();
            }
            String resolvedOrderCode = firstText(data, "order_invoice_number");
            if (resolvedOrderCode == null || resolvedOrderCode.isBlank()) {
                resolvedOrderCode = orderCode;
            }
            String orderStatus = firstText(data, "order_status");
            BigDecimal amount = decimalField(data, "order_amount");
            String providerTxId = resolveProviderTxId(data);
            String rawPayload = sanitizeRawPayload(data);
            return Optional.of(new SePayOrderSnapshot(
                    resolvedOrderCode, orderStatus, amount, providerTxId, rawPayload));
        } catch (RestClientResponseException ex) {
            log.warn("SePay order status check failed orderCode={} status={}", orderCode, ex.getStatusCode());
            return Optional.empty();
        } catch (Exception ex) {
            log.warn("SePay order status check failed orderCode={} status={}", orderCode, ex.getMessage());
            return Optional.empty();
        }
    }

    // Package-private for test seam: allows unit tests to inject a fake transport without network.
    SePayOrderStatusClient(SePayProperties properties, JsonMapper jsonMapper, RestClient restClient) {
        this.properties = properties;
        this.jsonMapper = jsonMapper;
        this.restClient = restClient;
    }

    private String resolveProviderTxId(JsonNode data) {
        JsonNode transactions = data.path("transactions");
        if (transactions.isArray() && !transactions.isEmpty()) {
            JsonNode first = transactions.get(0);
            String txId = firstText(first, "id", "transaction_id");
            if (txId != null && !txId.isBlank()) {
                return txId;
            }
        }
        String fallback = firstText(data, "order_id", "id");
        return fallback;
    }

    private String sanitizeRawPayload(JsonNode data) {
        try {
            String serialized = jsonMapper.writeValueAsString(data);
            if (serialized.length() > 4000) {
                return serialized.substring(0, 4000);
            }
            return serialized;
        } catch (Exception ex) {
            return "{}";
        }
    }

    private static String firstText(JsonNode node, String... fields) {
        if (node == null) {
            return null;
        }
        for (String field : fields) {
            JsonNode value = node.get(field);
            if (value == null || value.isNull()) {
                continue;
            }
            String text = value.asString();
            if (text != null && !text.isBlank()) {
                return text.trim();
            }
        }
        return null;
    }

    private static BigDecimal decimalField(JsonNode node, String field) {
        if (node == null) {
            return null;
        }
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        if (value.isNumber()) {
            return value.decimalValue();
        }
        try {
            String text = value.asString();
            return text == null || text.isBlank() ? null : new BigDecimal(text.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    public record SePayOrderSnapshot(
            String orderCode,
            String orderStatus,
            BigDecimal amount,
            String providerTxId,
            String rawPayload
    ) {
    }
}
