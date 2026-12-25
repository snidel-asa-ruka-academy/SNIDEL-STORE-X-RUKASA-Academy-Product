package com.snidel.store.analytics.service;

import com.snidel.store.analytics.dto.AnalyticsEventBatchRequest;
import com.snidel.store.analytics.dto.FunnelAnalyticsResponse;
import com.snidel.store.analytics.entity.ProductEvent;
import com.snidel.store.analytics.repository.ProductEventRepository;
import com.snidel.store.order.entity.Order;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.shared.exception.BadRequestException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class AnalyticsService {

    /** Whitelist cho client — TUYỆT ĐỐI không nhận ORDER_PAID từ client (chống giả mạo doanh thu). */
    public static final Set<String> CLIENT_ALLOWED_EVENTS = Set.of(
            "VIEW_PDP",
            "USE_SIZE_TWIN",
            "USE_TRYON",
            "USE_PERSONAL_COLOR",
            "USE_AI_STYLIST",
            "STYLIST_ACTION_CONFIRMED",
            "ADD_TO_CART",
            "CHECKOUT_START"
    );

    public static final Set<String> AI_TOOL_EVENTS = Set.of(
            "USE_SIZE_TWIN",
            "USE_TRYON",
            "USE_PERSONAL_COLOR",
            "USE_AI_STYLIST"
    );

    private static final Set<String> FORBIDDEN_PII_KEYS = Set.of(
            "email", "phone", "address", "recipientname", "recipientphone", "shippingaddress"
    );
    private static final int MAX_METADATA_BYTES = 512;

    private final ProductEventRepository eventRepository;
    private final OrderRepository orderRepository;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    @Transactional
    public int ingestBatch(AnalyticsEventBatchRequest request, Long userId) {
        if (request == null || request.events() == null || request.events().isEmpty()) {
            return 0;
        }
        List<ProductEvent> entities = new ArrayList<>(request.events().size());
        for (AnalyticsEventBatchRequest.EventItem item : request.events()) {
            String type = item.eventType().trim().toUpperCase(Locale.ROOT);
            if (!CLIENT_ALLOWED_EVENTS.contains(type)) {
                throw new BadRequestException(
                        "INVALID_EVENT_TYPE",
                        "Loại sự kiện không hợp lệ hoặc không được phép gửi từ client: " + type,
                        "eventType"
                );
            }
            String metaJson = serializeSafeMetadata(item.metadata());
            String platform = item.platform() != null && "MOBILE".equalsIgnoreCase(item.platform().trim())
                    ? "MOBILE" : "WEB";
            entities.add(ProductEvent.builder()
                    .sessionId(item.sessionId().trim())
                    .userId(userId)
                    .eventType(type)
                    .productId(item.productId())
                    .orderCode(item.orderCode())
                    .platform(platform)
                    .metadata(metaJson)
                    .build());
        }
        eventRepository.saveAll(entities);
        return entities.size();
    }

    @Transactional
    public void recordServerOrderPaid(String sessionId, Long userId, String orderCode) {
        if (orderCode == null || orderCode.isBlank()) {
            return;
        }
        String sid = (sessionId == null || sessionId.isBlank()) ? "server:" + orderCode : sessionId.trim();
        eventRepository.save(ProductEvent.builder()
                .sessionId(sid)
                .userId(userId)
                .eventType("ORDER_PAID")
                .orderCode(orderCode)
                .platform("WEB")
                .build());
    }

    @Transactional(readOnly = true)
    public FunnelAnalyticsResponse getFunnel(int days) {
        int safeDays = Math.min(Math.max(1, days), 180);
        Instant from = Instant.now(clock).minus(safeDays, ChronoUnit.DAYS);
        List<ProductEvent> events = eventRepository.findByCreatedAtGreaterThanEqual(from);

        Map<String, Set<String>> sessionEvents = new HashMap<>();
        Map<String, Set<String>> sessionOrderCodes = new HashMap<>();
        Set<String> allOrderCodes = new HashSet<>();

        for (ProductEvent ev : events) {
            sessionEvents.computeIfAbsent(ev.getSessionId(), k -> new HashSet<>()).add(ev.getEventType());
            if ("ORDER_PAID".equals(ev.getEventType()) && ev.getOrderCode() != null) {
                sessionOrderCodes.computeIfAbsent(ev.getSessionId(), k -> new HashSet<>()).add(ev.getOrderCode());
                allOrderCodes.add(ev.getOrderCode());
            }
        }

        Map<String, BigDecimal> orderTotals = new HashMap<>();
        if (!allOrderCodes.isEmpty()) {
            for (String code : allOrderCodes) {
                orderRepository.findByOrderCode(code)
                        .map(Order::getTotalAmount)
                        .ifPresent(total -> orderTotals.put(code, total));
            }
        }

        Set<String> aiSessions = new HashSet<>();
        Set<String> baselineSessions = new HashSet<>();
        for (Map.Entry<String, Set<String>> e : sessionEvents.entrySet()) {
            boolean usedAi = e.getValue().stream().anyMatch(AI_TOOL_EVENTS::contains);
            if (usedAi) {
                aiSessions.add(e.getKey());
            } else if (e.getValue().contains("VIEW_PDP")) {
                baselineSessions.add(e.getKey());
            }
        }

        List<FunnelAnalyticsResponse.ToolBreakdown> breakdown = new ArrayList<>();
        for (String tool : List.of("USE_SIZE_TWIN", "USE_TRYON", "USE_PERSONAL_COLOR", "USE_AI_STYLIST")) {
            long total = 0;
            long paid = 0;
            for (Map.Entry<String, Set<String>> e : sessionEvents.entrySet()) {
                if (e.getValue().contains(tool)) {
                    total++;
                    if (e.getValue().contains("ORDER_PAID")) paid++;
                }
            }
            breakdown.add(new FunnelAnalyticsResponse.ToolBreakdown(tool, total, paid, rate(paid, total)));
        }

        return new FunnelAnalyticsResponse(
                safeDays,
                computeSegment(aiSessions, sessionEvents, sessionOrderCodes, orderTotals),
                computeSegment(baselineSessions, sessionEvents, sessionOrderCodes, orderTotals),
                breakdown
        );
    }

    @Scheduled(cron = "0 0 3 * * *")
    @Transactional
    public int purgeOldEvents() {
        Instant cutoff = Instant.now(clock).minus(180, ChronoUnit.DAYS);
        int deleted = eventRepository.deleteOlderThanBatch(cutoff);
        if (deleted > 0) {
            log.info("Purged {} old product_events before {}", deleted, cutoff);
        }
        return deleted;
    }

    private FunnelAnalyticsResponse.SegmentStats computeSegment(
            Set<String> sessions,
            Map<String, Set<String>> sessionEvents,
            Map<String, Set<String>> sessionOrderCodes,
            Map<String, BigDecimal> orderTotals
    ) {
        long count = sessions.size();
        long atc = 0;
        long checkout = 0;
        long paid = 0;
        BigDecimal revenue = BigDecimal.ZERO;

        for (String sid : sessions) {
            Set<String> evs = sessionEvents.getOrDefault(sid, Set.of());
            if (evs.contains("ADD_TO_CART")) atc++;
            if (evs.contains("CHECKOUT_START")) checkout++;
            if (evs.contains("ORDER_PAID")) {
                paid++;
                for (String code : sessionOrderCodes.getOrDefault(sid, Set.of())) {
                    revenue = revenue.add(orderTotals.getOrDefault(code, BigDecimal.ZERO));
                }
            }
        }
        return new FunnelAnalyticsResponse.SegmentStats(
                count, atc, checkout, paid,
                rate(atc, count), rate(checkout, count), rate(paid, count), revenue
        );
    }

    private String serializeSafeMetadata(Map<String, Object> metadata) {
        if (metadata == null || metadata.isEmpty()) {
            return null;
        }
        for (String key : metadata.keySet()) {
            String normalized = key == null ? "" : key.toLowerCase(Locale.ROOT).replace("_", "").replace("-", "");
            if (FORBIDDEN_PII_KEYS.contains(normalized)) {
                throw new BadRequestException("PII_NOT_ALLOWED", "Metadata không được chứa dữ liệu cá nhân: " + key, "metadata");
            }
        }
        try {
            String json = jsonMapper.writeValueAsString(metadata);
            if (json.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > MAX_METADATA_BYTES) {
                throw new BadRequestException("METADATA_TOO_LARGE", "Metadata vượt quá 512 bytes.", "metadata");
            }
            return json;
        } catch (BadRequestException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BadRequestException("INVALID_METADATA", "Metadata không hợp lệ.", "metadata");
        }
    }

    private static double rate(long num, long denom) {
        if (denom <= 0) return 0.0;
        return Math.round((num * 10000.0) / denom) / 100.0;
    }
}
