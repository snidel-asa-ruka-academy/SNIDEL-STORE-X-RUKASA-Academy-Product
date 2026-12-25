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
import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.payment.strategy.CodPaymentStrategy;
import com.snidel.store.payment.strategy.HmacSigner;
import com.snidel.store.payment.strategy.PaymentStrategyFactory;
import com.snidel.store.payment.strategy.SePayOrderStatusClient;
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
import org.springframework.jdbc.core.RowMapper;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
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
    @Mock private SePayOrderStatusClient sePayOrderStatusClient;

    private SePayProperties sePayProperties;
    private PaymentService paymentService;

    @BeforeEach
    void setUp() {
        sePayProperties = new SePayProperties("snidel_merchant", "top_secret_key", "https://pay-sandbox.sepay.vn/v1/checkout/init", 300, 30);
        PaymentStrategyFactory factory = new PaymentStrategyFactory(List.of(
                new CodPaymentStrategy(paymentTransactionRepository),
                new SePayPaymentStrategy(paymentTransactionRepository, sePayProperties)
        ));
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        lenient().when(txManager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        paymentService = new PaymentService(
                paymentTransactionRepository,
                factory,
                sePayProperties,
                identityApi,
                jdbcClient,
                eventPublisher,
                JsonMapper.builder().build(),
                Clock.systemUTC(),
                sePayOrderStatusClient,
                txManager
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

    // ------------------------------------------------------------------
    // SePay PG API reconciliation via GET /{orderCode}/status
    // ------------------------------------------------------------------

    private void stubPaymentStatusLookup(String orderCode, PaymentStatus status, BigDecimal total) throws Exception {
        when(identityApi.requireActiveUser("uid-1"))
                .thenReturn(new AuthenticatedUser(7L, "uid-1", "a@snidel.vn", "Anh", "CUSTOMER", false));
        when(jdbcClient.sql(anyString())).thenReturn(statementSpec);
        lenient().when(statementSpec.param(anyString(), any())).thenReturn(statementSpec);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<RowMapper<Object>> mapperCaptor = ArgumentCaptor.forClass(RowMapper.class);
        lenient().when(statementSpec.query(mapperCaptor.capture())).thenReturn(mappedQuerySpec);
        lenient().when(mappedQuerySpec.optional()).thenAnswer(inv -> {
            RowMapper<Object> mapper = mapperCaptor.getValue();
            ResultSet rs = mock(ResultSet.class);
            lenient().when(rs.getLong("id")).thenReturn(42L);
            lenient().when(rs.getString("order_code")).thenReturn(orderCode);
            lenient().when(rs.getObject("user_id", Long.class)).thenReturn(7L);
            lenient().when(rs.getString("payment_method")).thenReturn("SEPAY");
            lenient().when(rs.getString("payment_status")).thenReturn(status.name());
            lenient().when(rs.getBigDecimal("total_amount")).thenReturn(total);
            return Optional.ofNullable(mapper.mapRow(rs, 0));
        });
        lenient().when(paymentTransactionRepository.findFirstByOrderIdAndTypeAndStatusOrderByCreatedAtDesc(
                42L, PaymentTransactionType.PAYMENT, PaymentTransactionStatus.SUCCEEDED))
                .thenReturn(Optional.empty());
    }

    @Test
    void getPaymentStatus_sepayUnpaid_capturedMatchingAmount_marksPaidAndReturnsPaid() throws Exception {
        String orderCode = "SO-2026-VXU3VVN7";
        AtomicReference<PaymentStatus> dbStatus = new AtomicReference<>(PaymentStatus.UNPAID);
        when(identityApi.requireActiveUser("uid-1"))
                .thenReturn(new AuthenticatedUser(7L, "uid-1", "a@snidel.vn", "Anh", "CUSTOMER", false));
        when(jdbcClient.sql(anyString())).thenReturn(statementSpec);
        lenient().when(statementSpec.param(anyString(), any())).thenReturn(statementSpec);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<RowMapper<Object>> mapperCaptor = ArgumentCaptor.forClass(RowMapper.class);
        lenient().when(statementSpec.query(mapperCaptor.capture())).thenReturn(mappedQuerySpec);
        lenient().when(mappedQuerySpec.optional()).thenAnswer(inv -> {
            RowMapper<Object> mapper = mapperCaptor.getValue();
            ResultSet rs = mock(ResultSet.class);
            lenient().when(rs.getLong("id")).thenReturn(42L);
            lenient().when(rs.getString("order_code")).thenReturn(orderCode);
            lenient().when(rs.getObject("user_id", Long.class)).thenReturn(7L);
            lenient().when(rs.getString("payment_method")).thenReturn("SEPAY");
            lenient().when(rs.getString("payment_status")).thenReturn(dbStatus.get().name());
            lenient().when(rs.getString("status")).thenReturn("PENDING");
            lenient().when(rs.getBigDecimal("total_amount")).thenReturn(new BigDecimal("2150000"));
            lenient().when(rs.getString("guest_email")).thenReturn("a@snidel.vn");
            return Optional.ofNullable(mapper.mapRow(rs, 0));
        });
        lenient().when(paymentTransactionRepository.findFirstByOrderIdAndTypeAndStatusOrderByCreatedAtDesc(
                42L, PaymentTransactionType.PAYMENT, PaymentTransactionStatus.SUCCEEDED))
                .thenAnswer(inv -> dbStatus.get() == PaymentStatus.PAID
                        ? Optional.of(PaymentTransaction.builder()
                                .orderId(42L).orderCode(orderCode).provider(PaymentMethod.SEPAY)
                                .type(PaymentTransactionType.PAYMENT).amount(new BigDecimal("2150000"))
                                .status(PaymentTransactionStatus.SUCCEEDED)
                                .paidAt(Instant.now()).build())
                        : Optional.empty());
        when(sePayOrderStatusClient.fetchOrderDetail(orderCode)).thenReturn(Optional.of(
                new SePayOrderStatusClient.SePayOrderSnapshot(
                        orderCode, "CAPTURED", new BigDecimal("2150000"), "tx-rec-1",
                        "{\"order_invoice_number\":\"" + orderCode + "\"}")));
        when(paymentTransactionRepository.existsByProviderAndProviderTransactionId(PaymentMethod.SEPAY, "tx-rec-1"))
                .thenReturn(false);
        when(paymentTransactionRepository.saveAndFlush(any(PaymentTransaction.class))).thenAnswer(inv -> {
            PaymentTransaction tx = inv.getArgument(0);
            tx.setId(501L);
            if (tx.getStatus() == PaymentTransactionStatus.SUCCEEDED) {
                dbStatus.set(PaymentStatus.PAID);
            }
            return tx;
        });

        var response = paymentService.getPaymentStatus("uid-1", orderCode);

        assertThat(response.paymentStatus()).isEqualTo(PaymentStatus.PAID);
        verify(sePayOrderStatusClient).fetchOrderDetail(orderCode);
        ArgumentCaptor<PaymentWebhookVerifiedEvent> eventCaptor = ArgumentCaptor.forClass(PaymentWebhookVerifiedEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        assertThat(eventCaptor.getValue().orderCode()).isEqualTo(orderCode);
        assertThat(eventCaptor.getValue().amount()).isEqualByComparingTo("2150000");
    }

    @Test
    void getPaymentStatus_sepayUnpaid_notYetCaptured_keepsUnpaid() throws Exception {
        String orderCode = "SO-2026-A7ADA5V2";
        stubPaymentStatusLookup(orderCode, PaymentStatus.UNPAID, new BigDecimal("2150000"));
        when(sePayOrderStatusClient.fetchOrderDetail(orderCode)).thenReturn(Optional.of(
                new SePayOrderStatusClient.SePayOrderSnapshot(
                        orderCode, "AUTHENTICATION_NOT_NEEDED", new BigDecimal("2150000"), "tx-rec-2", "{}")));

        var response = paymentService.getPaymentStatus("uid-1", orderCode);

        assertThat(response.paymentStatus()).isEqualTo(PaymentStatus.UNPAID);
        verify(sePayOrderStatusClient).fetchOrderDetail(orderCode);
        verify(paymentTransactionRepository, never()).saveAndFlush(any(PaymentTransaction.class));
        verify(eventPublisher, never()).publishEvent(any(PaymentWebhookVerifiedEvent.class));
    }

    @Test
    void getPaymentStatus_sepayUnpaid_capturedAmountMismatch_recordsMismatchNotPaid() throws Exception {
        String orderCode = "SO-2026-7XYCFF3U";
        stubPaymentStatusLookup(orderCode, PaymentStatus.UNPAID, new BigDecimal("2150000"));
        when(sePayOrderStatusClient.fetchOrderDetail(orderCode)).thenReturn(Optional.of(
                new SePayOrderStatusClient.SePayOrderSnapshot(
                        orderCode, "CAPTURED", new BigDecimal("100000"), "tx-rec-3", "{}")));
        when(paymentTransactionRepository.existsByProviderAndProviderTransactionId(PaymentMethod.SEPAY, "tx-rec-3"))
                .thenReturn(false);
        ArgumentCaptor<PaymentTransaction> txCaptor = ArgumentCaptor.forClass(PaymentTransaction.class);
        when(paymentTransactionRepository.saveAndFlush(any(PaymentTransaction.class))).thenAnswer(inv -> {
            PaymentTransaction tx = inv.getArgument(0);
            tx.setId(502L);
            return tx;
        });

        var response = paymentService.getPaymentStatus("uid-1", orderCode);

        assertThat(response.paymentStatus()).isEqualTo(PaymentStatus.UNPAID);
        verify(paymentTransactionRepository).saveAndFlush(txCaptor.capture());
        assertThat(txCaptor.getValue().getStatus()).isEqualTo(PaymentTransactionStatus.AMOUNT_MISMATCH);
        verify(eventPublisher, never()).publishEvent(any(PaymentWebhookVerifiedEvent.class));
    }

    @Test
    void getPaymentStatus_sepayAlreadyPaid_doesNotCallSePayClient() throws Exception {
        String orderCode = "SO-2026-PAID0001";
        stubPaymentStatusLookup(orderCode, PaymentStatus.PAID, new BigDecimal("2150000"));

        var response = paymentService.getPaymentStatus("uid-1", orderCode);

        assertThat(response.paymentStatus()).isEqualTo(PaymentStatus.PAID);
        verify(sePayOrderStatusClient, never()).fetchOrderDetail(anyString());
    }

    @Test
    void getPaymentStatus_sepayUnpaid_throttleWithinSixSeconds_callsClientOnce() throws Exception {
        String orderCode = "SO-2026-THROTTLE";
        stubPaymentStatusLookup(orderCode, PaymentStatus.UNPAID, new BigDecimal("2150000"));
        when(sePayOrderStatusClient.fetchOrderDetail(orderCode)).thenReturn(Optional.of(
                new SePayOrderStatusClient.SePayOrderSnapshot(
                        orderCode, "AUTHENTICATION_NOT_NEEDED", new BigDecimal("2150000"), null, "{}")));

        paymentService.getPaymentStatus("uid-1", orderCode);
        paymentService.getPaymentStatus("uid-1", orderCode);

        verify(sePayOrderStatusClient, times(1)).fetchOrderDetail(orderCode);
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

    @Test
    void initiateBalancePayment_createsInitiatedTxWithBalInvoiceCode() {
        when(paymentTransactionRepository.countByOrderIdAndType(42L, PaymentTransactionType.PAYMENT))
                .thenReturn(1L);

        PaymentSessionResponse session = paymentService.initiateBalancePayment(
                42L, "SO-2026-ABCDEFGH", new BigDecimal("1500000"));

        assertThat(session.provider()).isEqualTo(PaymentMethod.SEPAY);
        assertThat(session.requiresRedirect()).isTrue();
        assertThat(session.formFields().get("order_invoice_number")).isEqualTo("SO-2026-ABCDEFGH-BAL");
        assertThat(session.formFields().get("order_amount")).isEqualTo("1500000");
        assertThat(session.formFields().get("order_description")).isEqualTo("Thanh toan phan con lai don hang SO-2026-ABCDEFGH");

        ArgumentCaptor<PaymentTransaction> txCaptor = ArgumentCaptor.forClass(PaymentTransaction.class);
        verify(paymentTransactionRepository).save(txCaptor.capture());
        PaymentTransaction tx = txCaptor.getValue();
        assertThat(tx.getOrderId()).isEqualTo(42L);
        assertThat(tx.getOrderCode()).isEqualTo("SO-2026-ABCDEFGH");
        assertThat(tx.getMerchantRequestId()).isEqualTo("SO-2026-ABCDEFGH-BAL-2");
        assertThat(tx.getAmount()).isEqualByComparingTo("1500000");
        assertThat(tx.getStatus()).isEqualTo(PaymentTransactionStatus.INITIATED);
    }

    @Test
    void webhook_preorderDeposit_usesPendingTxAmountAndPublishesPartiallyPaid() throws SQLException {
        String body = """
                {"id":"tx-dep-1","order_invoice_number":"SO-2026-ABCDEFGH","amount":450000,"status":"PAID"}
                """;
        stubLockedOrderLookup("SO-2026-ABCDEFGH");
        when(paymentTransactionRepository.existsByProviderAndProviderTransactionId(PaymentMethod.SEPAY, "tx-dep-1"))
                .thenReturn(false);
        PaymentTransaction pendingTx = PaymentTransaction.builder()
                .orderId(42L)
                .orderCode("SO-2026-ABCDEFGH")
                .provider(PaymentMethod.SEPAY)
                .type(PaymentTransactionType.PAYMENT)
                .amount(new BigDecimal("450000"))
                .currency("VND")
                .status(PaymentTransactionStatus.PENDING)
                .build();
        pendingTx.setId(77L);
        when(paymentTransactionRepository.findFirstByOrderIdAndStatusOrderByIdDesc(42L, PaymentTransactionStatus.PENDING))
                .thenReturn(Optional.of(pendingTx));
        when(paymentTransactionRepository.saveAndFlush(any(PaymentTransaction.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(paymentTransactionRepository.sumSucceededPaymentsByOrderId(42L)).thenReturn(new BigDecimal("450000"));

        var result = paymentService.handleSePayWebhook(body, null, null, "top_secret_key");

        assertThat(result).containsEntry("success", true);
        ArgumentCaptor<PaymentWebhookVerifiedEvent> eventCaptor =
                ArgumentCaptor.forClass(PaymentWebhookVerifiedEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        PaymentWebhookVerifiedEvent event = eventCaptor.getValue();
        assertThat(event.orderId()).isEqualTo(42L);
        assertThat(event.orderCode()).isEqualTo("SO-2026-ABCDEFGH");
        assertThat(event.amount()).isEqualByComparingTo("450000");
        assertThat(event.fullyPaid()).isFalse();
        assertThat(event.lateWebhook()).isFalse();
    }

    @Test
    void webhook_balancePayment_stripsBalSuffixAndPublishesFullyPaid() throws SQLException {
        String body = """
                {"id":"tx-bal-1","order_invoice_number":"SO-2026-ABCDEFGH-BAL","amount":1700000,"status":"PAID"}
                """;
        stubLockedOrderLookup("SO-2026-ABCDEFGH");
        when(paymentTransactionRepository.existsByProviderAndProviderTransactionId(PaymentMethod.SEPAY, "tx-bal-1"))
                .thenReturn(false);
        PaymentTransaction pendingTx = PaymentTransaction.builder()
                .orderId(42L)
                .orderCode("SO-2026-ABCDEFGH")
                .provider(PaymentMethod.SEPAY)
                .type(PaymentTransactionType.PAYMENT)
                .amount(new BigDecimal("1700000"))
                .currency("VND")
                .status(PaymentTransactionStatus.PENDING)
                .build();
        pendingTx.setId(78L);
        when(paymentTransactionRepository.findFirstByOrderIdAndStatusOrderByIdDesc(42L, PaymentTransactionStatus.PENDING))
                .thenReturn(Optional.of(pendingTx));
        when(paymentTransactionRepository.saveAndFlush(any(PaymentTransaction.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(paymentTransactionRepository.sumSucceededPaymentsByOrderId(42L)).thenReturn(new BigDecimal("2150000"));

        var result = paymentService.handleSePayWebhook(body, null, null, "top_secret_key");

        assertThat(result).containsEntry("success", true);
        ArgumentCaptor<PaymentWebhookVerifiedEvent> eventCaptor =
                ArgumentCaptor.forClass(PaymentWebhookVerifiedEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        PaymentWebhookVerifiedEvent event = eventCaptor.getValue();
        assertThat(event.orderCode()).isEqualTo("SO-2026-ABCDEFGH");
        assertThat(event.amount()).isEqualByComparingTo("1700000");
        assertThat(event.fullyPaid()).isTrue();
    }
}
