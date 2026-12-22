package com.snidel.store.payment.service;

import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.payment.api.PaymentSessionResponse;
import com.snidel.store.payment.api.RefundResult;
import com.snidel.store.payment.api.PaymentMethod;
import com.snidel.store.payment.api.PaymentStatus;
import com.snidel.store.payment.domain.PaymentTransactionStatus;
import com.snidel.store.payment.domain.PaymentTransactionType;
import com.snidel.store.payment.entity.PaymentTransaction;
import com.snidel.store.payment.repository.PaymentTransactionRepository;
import com.snidel.store.payment.strategy.CodPaymentStrategy;
import com.snidel.store.payment.strategy.HmacSigner;
import com.snidel.store.payment.strategy.PaymentStrategyFactory;
import com.snidel.store.payment.strategy.SePayPaymentStrategy;
import com.snidel.store.shared.config.SePayProperties;
import com.snidel.store.shared.event.PaymentWebhookVerifiedEvent;
import com.snidel.store.shared.exception.ConflictException;
import com.snidel.store.shared.exception.UnauthorizedException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PaymentServiceTest {

    @Mock private PaymentTransactionRepository paymentTransactionRepository;
    @Mock private IdentityApi identityApi;
    @Mock private JdbcClient jdbcClient;
    @Mock private JdbcClient.StatementSpec statementSpec;
    @Mock private JdbcClient.MappedQuerySpec<Object> mappedQuerySpec;
    @Mock private ApplicationEventPublisher eventPublisher;

    private SePayProperties sePayProperties;
    private PaymentService paymentService;

    @BeforeEach
    void setUp() {
        sePayProperties = new SePayProperties("snidel_merchant", "top_secret_key", "https://pay-sandbox.sepay.vn/v1/checkout/init", 300, 30);
        PaymentStrategyFactory factory = new PaymentStrategyFactory(List.of(
                new CodPaymentStrategy(paymentTransactionRepository),
                new SePayPaymentStrategy(paymentTransactionRepository, sePayProperties)
        ));
        paymentService = new PaymentService(
                paymentTransactionRepository,
                factory,
                sePayProperties,
                identityApi,
                jdbcClient,
                eventPublisher,
                JsonMapper.builder().build(),
                Clock.systemUTC()
        );
    }

    @Test
    void initiateSePay_returnsSignedCheckoutFormFields() {
        PaymentSessionResponse session = paymentService.initiatePayment(1L, "SO-2026-100001", PaymentMethod.SEPAY, new BigDecimal("3490000.00"));

        assertThat(session.provider()).isEqualTo(PaymentMethod.SEPAY);
        assertThat(session.requiresRedirect()).isTrue();
        assertThat(session.formFields()).containsKeys("merchant", "order_amount", "order_invoice_number", "signature");
        assertThat(session.formFields()).doesNotContainKey("merchant_request_id");
        assertThat(session.formFields().get("order_amount")).isEqualTo("3490000");
        assertThat(session.formFields().get("order_amount")).doesNotContain(".00");

        String signature = session.formFields().get("signature");
        assertThat(signature).isNotBlank();
        byte[] decoded = Base64.getDecoder().decode(signature);
        assertThat(decoded).hasSize(32);

        String signingData = "order_amount=3490000,merchant=snidel_merchant,currency=VND,operation=PURCHASE,"
                + "order_description=Thanh toan don hang SO-2026-100001,order_invoice_number=SO-2026-100001,"
                + "payment_method=BANK_TRANSFER";
        assertThat(signature).isEqualTo(HmacSigner.hmacSha256Base64(signingData, "top_secret_key"));
    }

    @Test
    void webhook_rejectsInvalidSignatureOrExpiredTimestamp() {
        String body = "{\"id\":\"tx1\",\"order_invoice_number\":\"SO-2026-100001\",\"amount\":3490000}";
        String nowTs = String.valueOf(Instant.now().getEpochSecond());
        String oldTs = String.valueOf(Instant.now().minusSeconds(600).getEpochSecond());

        assertThatThrownBy(() -> paymentService.handleSePayWebhook(body, "sha256=deadbeef", nowTs))
                .isInstanceOf(UnauthorizedException.class);

        String validSigForOldTs = "sha256=" + HmacSigner.hmacSha256Hex(oldTs + "." + body, "top_secret_key");
        assertThatThrownBy(() -> paymentService.handleSePayWebhook(body, validSigForOldTs, oldTs))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void webhook_nestedSePayPgOrderPaid_withValidSecretKey_marksSucceededAndPublishesVerifiedEvent() throws SQLException {
        String body = """
                {
                  "timestamp": 1757058220,
                  "notification_type": "ORDER_PAID",
                  "order": {
                    "id": "order-sepay-1",
                    "order_status": "CAPTURED",
                    "order_amount": "2150000.00",
                    "order_invoice_number": "SO-2026-9TMVMZRF"
                  },
                  "transaction": {
                    "id": "tx-inner-1",
                    "transaction_id": "68ba94ac80123",
                    "transaction_status": "APPROVED",
                    "transaction_amount": "2150000"
                  }
                }
                """;

        stubLockedOrderLookup("SO-2026-9TMVMZRF");
        when(paymentTransactionRepository.existsByProviderAndProviderTransactionId(PaymentMethod.SEPAY, "68ba94ac80123"))
                .thenReturn(false);
        when(paymentTransactionRepository.saveAndFlush(any(PaymentTransaction.class))).thenAnswer(inv -> {
            PaymentTransaction tx = inv.getArgument(0);
            tx.setId(99L);
            return tx;
        });

        var result = paymentService.handleSePayWebhook(body, null, null, "top_secret_key");

        assertThat(result).containsEntry("success", true);
        ArgumentCaptor<PaymentWebhookVerifiedEvent> eventCaptor = ArgumentCaptor.forClass(PaymentWebhookVerifiedEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        assertThat(eventCaptor.getValue().orderCode()).isEqualTo("SO-2026-9TMVMZRF");
        assertThat(eventCaptor.getValue().amount()).isEqualByComparingTo("2150000");
    }

    @Test
    void webhook_nestedSePayPg_withWrongSecretKey_throwsUnauthorized() {
        String body = """
                {
                  "timestamp": 1757058220,
                  "notification_type": "ORDER_PAID",
                  "order": {
                    "id": "order-sepay-1",
                    "order_status": "CAPTURED",
                    "order_amount": "2150000.00",
                    "order_invoice_number": "SO-2026-9TMVMZRF"
                  },
                  "transaction": {
                    "id": "tx-inner-1",
                    "transaction_id": "68ba94ac80123",
                    "transaction_status": "APPROVED",
                    "transaction_amount": "2150000"
                  }
                }
                """;

        assertThatThrownBy(() -> paymentService.handleSePayWebhook(body, null, null, "wrong-secret-key"))
                .isInstanceOf(UnauthorizedException.class);
        verify(eventPublisher, never()).publishEvent(any(PaymentWebhookVerifiedEvent.class));
    }

    @Test
    void webhook_nestedSePayPgOrderVoid_doesNotMarkSucceeded() throws SQLException {
        String body = """
                {
                  "timestamp": 1757058220,
                  "notification_type": "ORDER_VOID",
                  "order": {
                    "id": "order-sepay-2",
                    "order_status": "VOIDED",
                    "order_amount": "2150000.00",
                    "order_invoice_number": "SO-2026-9TMVMZRF"
                  },
                  "transaction": {
                    "id": "tx-inner-2",
                    "transaction_id": "68ba94ac80124",
                    "transaction_status": "FAILED",
                    "transaction_amount": "2150000"
                  }
                }
                """;

        stubLockedOrderLookup("SO-2026-9TMVMZRF");
        when(paymentTransactionRepository.existsByProviderAndProviderTransactionId(PaymentMethod.SEPAY, "68ba94ac80124"))
                .thenReturn(false);
        ArgumentCaptor<PaymentTransaction> txCaptor = ArgumentCaptor.forClass(PaymentTransaction.class);
        when(paymentTransactionRepository.saveAndFlush(any(PaymentTransaction.class))).thenAnswer(inv -> {
            PaymentTransaction tx = inv.getArgument(0);
            tx.setId(100L);
            return tx;
        });

        var result = paymentService.handleSePayWebhook(body, null, null, "top_secret_key");

        assertThat(result).containsEntry("success", true);
        verify(paymentTransactionRepository).saveAndFlush(txCaptor.capture());
        assertThat(txCaptor.getValue().getStatus()).isNotEqualTo(PaymentTransactionStatus.SUCCEEDED);
        verify(eventPublisher, never()).publishEvent(any(PaymentWebhookVerifiedEvent.class));
    }

    private void stubLockedOrderLookup(String orderCode) throws SQLException {
        when(jdbcClient.sql(anyString())).thenReturn(statementSpec);
        when(statementSpec.param("orderCode", orderCode)).thenReturn(statementSpec);
        ArgumentCaptor<org.springframework.jdbc.core.RowMapper> mapperCaptor =
                ArgumentCaptor.forClass(org.springframework.jdbc.core.RowMapper.class);
        when(statementSpec.query(mapperCaptor.capture())).thenReturn(mappedQuerySpec);
        when(mappedQuerySpec.optional()).thenAnswer(inv -> {
            org.springframework.jdbc.core.RowMapper<Object> mapper =
                    (org.springframework.jdbc.core.RowMapper<Object>) mapperCaptor.getValue();
            ResultSet rs = org.mockito.Mockito.mock(ResultSet.class);
            when(rs.getLong("id")).thenReturn(42L);
            when(rs.getString("order_code")).thenReturn(orderCode);
            when(rs.getString("status")).thenReturn("PENDING");
            when(rs.getString("payment_status")).thenReturn("UNPAID");
            when(rs.getBigDecimal("total_amount")).thenReturn(new BigDecimal("2150000"));
            when(rs.getObject("user_id", Long.class)).thenReturn(7L);
            when(rs.getString("guest_email")).thenReturn(null);
            Object row = mapper.mapRow(rs, 0);
            return Optional.ofNullable(row);
        });
    }

    @Test
    void recordManualRefund_enforcesPaidCapAndComputesPaymentStatus() {
        PaymentTransaction paid = PaymentTransaction.builder()
                .orderId(1L).orderCode("SO-2026-100001").provider(PaymentMethod.SEPAY)
                .type(PaymentTransactionType.PAYMENT).amount(new BigDecimal("3000000"))
                .status(PaymentTransactionStatus.SUCCEEDED).build();
        paid.setId(10L);

        when(paymentTransactionRepository.findFirstByOrderIdAndTypeAndStatusOrderByCreatedAtDesc(
                1L, PaymentTransactionType.PAYMENT, PaymentTransactionStatus.SUCCEEDED
        )).thenReturn(Optional.of(paid));
        when(paymentTransactionRepository.sumSucceededRefundsByOrderId(1L)).thenReturn(new BigDecimal("1000000"));

        // 1M + 2.5M > 3M -> ConflictException
        assertThatThrownBy(() -> paymentService.recordManualRefund(
                1L, "SO-2026-100001", new BigDecimal("3000000"), new BigDecimal("2500000"), "Over refund", null
        )).isInstanceOf(ConflictException.class);

        // 1M + 2M == 3M -> REFUNDED
        when(paymentTransactionRepository.saveAndFlush(any(PaymentTransaction.class))).thenAnswer(inv -> {
            PaymentTransaction tx = inv.getArgument(0);
            tx.setId(11L);
            return tx;
        });

        RefundResult result = paymentService.recordManualRefund(
                1L, "SO-2026-100001", new BigDecimal("3000000"), new BigDecimal("2000000"), "Hoàn đủ", "REF-1"
        );
        assertThat(result.orderPaymentStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(result.transactionId()).isEqualTo(11L);
    }
}
