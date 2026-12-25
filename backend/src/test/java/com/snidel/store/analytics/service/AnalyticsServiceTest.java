package com.snidel.store.analytics.service;

import com.snidel.store.analytics.dto.AnalyticsEventBatchRequest;
import com.snidel.store.analytics.dto.FunnelAnalyticsResponse;
import com.snidel.store.analytics.entity.ProductEvent;
import com.snidel.store.analytics.repository.ProductEventRepository;
import com.snidel.store.order.entity.Order;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.shared.exception.BadRequestException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AnalyticsServiceTest {

    @Mock private ProductEventRepository eventRepository;
    @Mock private OrderRepository orderRepository;

    private AnalyticsService service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-25T10:00:00Z"), ZoneOffset.UTC);
        service = new AnalyticsService(eventRepository, orderRepository, JsonMapper.builder().build(), clock);
    }

    @Test
    void ingestBatch_rejectsOrderPaidFromClientAndRejectsPiiMetadata() {
        var orderPaidReq = new AnalyticsEventBatchRequest(List.of(
                new AnalyticsEventBatchRequest.EventItem("s1", "ORDER_PAID", null, "SNI-1", "WEB", null)
        ));
        assertThatThrownBy(() -> service.ingestBatch(orderPaidReq, null))
                .isInstanceOf(BadRequestException.class)
                .extracting(ex -> ((BadRequestException) ex).getCode())
                .isEqualTo("INVALID_EVENT_TYPE");

        var piiReq = new AnalyticsEventBatchRequest(List.of(
                new AnalyticsEventBatchRequest.EventItem("s1", "VIEW_PDP", 1L, null, "WEB", Map.of("email", "a@b.com"))
        ));
        assertThatThrownBy(() -> service.ingestBatch(piiReq, null))
                .isInstanceOf(BadRequestException.class)
                .extracting(ex -> ((BadRequestException) ex).getCode())
                .isEqualTo("PII_NOT_ALLOWED");
    }

    @Test
    void getFunnel_computesAiAssistedVsBaselineConversion() {
        List<ProductEvent> events = List.of(
                ProductEvent.builder().sessionId("ai-1").eventType("VIEW_PDP").build(),
                ProductEvent.builder().sessionId("ai-1").eventType("USE_TRYON").build(),
                ProductEvent.builder().sessionId("ai-1").eventType("ADD_TO_CART").build(),
                ProductEvent.builder().sessionId("ai-1").eventType("ORDER_PAID").orderCode("SNI-100").build(),
                ProductEvent.builder().sessionId("base-1").eventType("VIEW_PDP").build(),
                ProductEvent.builder().sessionId("base-2").eventType("VIEW_PDP").build()
        );
        when(eventRepository.findByCreatedAtGreaterThanEqual(any())).thenReturn(events);
        when(orderRepository.findByOrderCode("SNI-100"))
                .thenReturn(Optional.of(Order.builder().orderCode("SNI-100").totalAmount(new BigDecimal("2500000")).build()));

        FunnelAnalyticsResponse res = service.getFunnel(30);

        assertThat(res.aiAssisted().sessionsCount()).isEqualTo(1);
        assertThat(res.aiAssisted().paidConversionRate()).isEqualTo(100.0);
        assertThat(res.aiAssisted().attributedRevenue()).isEqualByComparingTo("2500000");
        assertThat(res.baseline().sessionsCount()).isEqualTo(2);
        assertThat(res.baseline().paidConversionRate()).isEqualTo(0.0);
    }
}
