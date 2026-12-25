package com.snidel.store.payment.service;

import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.payment.api.PaymentApi;
import com.snidel.store.payment.api.PaymentSessionResponse;
import com.snidel.store.payment.api.RefundResult;
import com.snidel.store.payment.api.PaymentMethod;
import com.snidel.store.payment.api.PaymentStatus;
import com.snidel.store.payment.domain.PaymentTransactionStatus;
import com.snidel.store.payment.domain.PaymentTransactionType;
import com.snidel.store.payment.dto.response.PaymentStatusResponse;
import com.snidel.store.payment.entity.PaymentTransaction;
import com.snidel.store.payment.repository.PaymentTransactionRepository;
import com.snidel.store.payment.strategy.HmacSigner;
import com.snidel.store.payment.strategy.PaymentStrategyFactory;
import com.snidel.store.payment.strategy.SePayOrderStatusClient;
import com.snidel.store.shared.config.SePayProperties;
import com.snidel.store.shared.event.PaymentOutcomeEvent;
import com.snidel.store.shared.event.PaymentWebhookVerifiedEvent;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.ConflictException;
import com.snidel.store.shared.exception.NotFoundException;
import com.snidel.store.shared.exception.UnauthorizedException;
import com.snidel.store.shared.util.Texts;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
public class PaymentService implements PaymentApi {

    private static final long SEPAY_RECONCILE_THROTTLE_SECONDS = 6;

    private final PaymentTransactionRepository paymentTransactionRepository;
    private final PaymentStrategyFactory strategyFactory;
    private final SePayProperties sePayProperties;
    private final IdentityApi identityApi;
    private final JdbcClient jdbcClient;
    private final ApplicationEventPublisher eventPublisher;
    private final JsonMapper jsonMapper;
    private final Clock clock;
    private final SePayOrderStatusClient sePayOrderStatusClient;
    private final TransactionTemplate transactionTemplate;
    private final ConcurrentHashMap<String, Instant> sePayLastCheckByOrderCode = new ConcurrentHashMap<>();

    @Autowired
    public PaymentService(
            PaymentTransactionRepository paymentTransactionRepository,
            PaymentStrategyFactory strategyFactory,
            SePayProperties sePayProperties,
            IdentityApi identityApi,
            JdbcClient jdbcClient,
            ApplicationEventPublisher eventPublisher,
            JsonMapper jsonMapper,
            Clock clock,
            SePayOrderStatusClient sePayOrderStatusClient,
            PlatformTransactionManager transactionManager
    ) {
        this.paymentTransactionRepository = paymentTransactionRepository;
        this.strategyFactory = strategyFactory;
        this.sePayProperties = sePayProperties;
        this.identityApi = identityApi;
        this.jdbcClient = jdbcClient;
        this.eventPublisher = eventPublisher;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
        this.sePayOrderStatusClient = sePayOrderStatusClient;
        this.transactionTemplate = transactionManager != null ? new TransactionTemplate(transactionManager) : null;
    }

    // Kept for existing unit tests / manual wiring that predate reconciliation deps.
    public PaymentService(
            PaymentTransactionRepository paymentTransactionRepository,
            PaymentStrategyFactory strategyFactory,
            SePayProperties sePayProperties,
            IdentityApi identityApi,
            JdbcClient jdbcClient,
            ApplicationEventPublisher eventPublisher,
            JsonMapper jsonMapper,
            Clock clock
    ) {
        this(paymentTransactionRepository, strategyFactory, sePayProperties, identityApi, jdbcClient,
                eventPublisher, jsonMapper, clock, null, null);
    }

    @Override
    @Transactional
    public PaymentSessionResponse initiatePayment(Long orderId, String orderCode, PaymentMethod method, BigDecimal amount) {
        return strategyFactory.getStrategy(method).initiate(orderId, orderCode, amount, 1);
    }

    @Override
    @Transactional
    public PaymentSessionResponse retrySePayPayment(Long orderId, String orderCode, BigDecimal amount) {
        int nextAttempt = (int) paymentTransactionRepository.countByOrderIdAndType(orderId, PaymentTransactionType.PAYMENT) + 1;
        return strategyFactory.getStrategy(PaymentMethod.SEPAY).initiate(orderId, orderCode, amount, nextAttempt);
    }

    @Override
    @Transactional
    public PaymentSessionResponse initiateBalancePayment(Long orderId, String orderCode, BigDecimal remainingAmount) {
        int nextAttempt = (int) paymentTransactionRepository.countByOrderIdAndType(orderId, PaymentTransactionType.PAYMENT) + 1;
        return strategyFactory.getStrategy(PaymentMethod.SEPAY)
                .initiateBalance(orderId, orderCode, remainingAmount, nextAttempt);
    }

    @Override
    @Transactional
    public void markCodPaymentSucceeded(Long orderId, Instant paidAt) {
        Instant effectivePaidAt = paidAt != null ? paidAt : Instant.now(clock);
        paymentTransactionRepository
                .findFirstByOrderIdAndTypeAndStatusOrderByCreatedAtDesc(
                        orderId, PaymentTransactionType.PAYMENT, PaymentTransactionStatus.PENDING
                )
                .ifPresent(tx -> {
                    tx.setStatus(PaymentTransactionStatus.SUCCEEDED);
                    tx.setPaidAt(effectivePaidAt);
                    paymentTransactionRepository.save(tx);
                });
    }

    @Override
    @Transactional
    public void markOrderPaymentsTerminal(Long orderId, PaymentTransactionStatus terminalStatus) {
        paymentTransactionRepository.expireOrCancelActivePayments(orderId, terminalStatus);
    }

    @Override
    @Transactional
    public RefundResult recordManualRefund(
            Long orderId,
            String orderCode,
            BigDecimal orderPaidAmount,
            BigDecimal refundAmount,
            String reason,
            String providerTransactionId
    ) {
        if (refundAmount == null || refundAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BadRequestException("INVALID_REFUND_AMOUNT", "Số tiền hoàn phải lớn hơn 0.", "amount");
        }
        PaymentTransaction paidTx = paymentTransactionRepository
                .findFirstByOrderIdAndTypeAndStatusOrderByCreatedAtDesc(
                        orderId, PaymentTransactionType.PAYMENT, PaymentTransactionStatus.SUCCEEDED
                )
                .orElseThrow(() -> new ConflictException(
                        "NO_SUCCEEDED_PAYMENT",
                        "Đơn hàng chưa có giao dịch thanh toán thành công để hoàn tiền."
                ));

        BigDecimal alreadyRefunded = paymentTransactionRepository.sumSucceededRefundsByOrderId(orderId);
        BigDecimal totalAfterRefund = alreadyRefunded.add(refundAmount);
        if (totalAfterRefund.compareTo(orderPaidAmount) > 0) {
            throw new ConflictException(
                    "REFUND_EXCEEDS_PAID",
                    "Tổng số tiền hoàn không được vượt quá số tiền khách đã thanh toán.",
                    "amount"
            );
        }

        String normalizedProviderTx = Texts.normalizeBlankToNull(providerTransactionId);
        PaymentTransaction refundTx = PaymentTransaction.builder()
                .orderId(orderId)
                .orderCode(orderCode)
                .provider(paidTx.getProvider())
                .type(PaymentTransactionType.REFUND)
                .providerTransactionId(normalizedProviderTx)
                .relatedTransactionId(paidTx.getId())
                .amount(refundAmount)
                .currency("VND")
                .status(PaymentTransactionStatus.SUCCEEDED)
                .refundReason(reason.trim())
                .paidAt(Instant.now(clock))
                .build();
        PaymentTransaction saved = paymentTransactionRepository.saveAndFlush(refundTx);

        PaymentStatus newPaymentStatus = totalAfterRefund.compareTo(orderPaidAmount) == 0
                ? PaymentStatus.REFUNDED
                : PaymentStatus.PARTIALLY_REFUNDED;

        return new RefundResult(
                saved.getId(),
                orderCode,
                saved.getType(),
                saved.getStatus(),
                saved.getAmount(),
                newPaymentStatus,
                saved.getRefundReason(),
                saved.getCreatedAt() != null ? saved.getCreatedAt() : Instant.now(clock)
        );
    }

    // No surrounding @Transactional: the SePay PG detail call must run OUTSIDE any DB
    // transaction (network round-trip), while processVerifiedWebhook runs in its own
    // short TransactionTemplate transaction. The initial ownership/status read joins
    // whatever tx the repository/JdbcClient opens on its own.
    public PaymentStatusResponse getPaymentStatus(String firebaseUid, String orderCode) {
        AuthenticatedUser user = identityApi.requireActiveUser(firebaseUid);
        OrderPaymentRow row = loadOrderPaymentRow(orderCode);

        boolean isPrivileged = "STAFF".equals(user.role()) || "ADMIN".equals(user.role());
        if (!isPrivileged && (row.userId() == null || !row.userId().equals(user.id()))) {
            throw new NotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng.");
        }

        return resolvePaymentStatus(row);
    }

    @Override
    public PaymentStatusResponse getGuestPaymentStatus(String orderCode) {
        return resolvePaymentStatus(loadOrderPaymentRow(orderCode));
    }

    private PaymentStatusResponse resolvePaymentStatus(OrderPaymentRow row) {
        if (row.paymentMethod() == PaymentMethod.SEPAY
                && row.paymentStatus() == PaymentStatus.UNPAID
                && sePayOrderStatusClient != null) {
            reconcileWithSePay(row.orderCode());
            row = loadOrderPaymentRow(row.orderCode());
        }

        Instant paidAt = paymentTransactionRepository
                .findFirstByOrderIdAndTypeAndStatusOrderByCreatedAtDesc(
                        row.id(), PaymentTransactionType.PAYMENT, PaymentTransactionStatus.SUCCEEDED
                )
                .map(PaymentTransaction::getPaidAt)
                .orElse(null);

        return new PaymentStatusResponse(
                row.orderCode(),
                row.paymentMethod(),
                row.paymentStatus(),
                row.totalAmount(),
                paidAt
        );
    }

    private OrderPaymentRow loadOrderPaymentRow(String orderCode) {
        return jdbcClient.sql("""
                SELECT id, order_code, user_id, payment_method, payment_status, total_amount
                FROM orders
                WHERE order_code = :orderCode
                """)
                .param("orderCode", orderCode)
                .query((rs, rowNum) -> new OrderPaymentRow(
                        rs.getLong("id"),
                        rs.getString("order_code"),
                        rs.getObject("user_id", Long.class),
                        PaymentMethod.valueOf(rs.getString("payment_method")),
                        PaymentStatus.valueOf(rs.getString("payment_status")),
                        rs.getBigDecimal("total_amount")
                ))
                .optional()
                .orElseThrow(() -> new NotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng."));
    }

    private void reconcileWithSePay(String orderCode) {
        Instant now = Instant.now(clock);
        Instant last = sePayLastCheckByOrderCode.get(orderCode);
        if (last != null && now.isBefore(last.plusSeconds(SEPAY_RECONCILE_THROTTLE_SECONDS))) {
            return;
        }
        sePayLastCheckByOrderCode.put(orderCode, now);

        Optional<SePayOrderStatusClient.SePayOrderSnapshot> snapshotOpt;
        try {
            snapshotOpt = sePayOrderStatusClient.fetchOrderDetail(orderCode);
        } catch (Exception ex) {
            log.warn("SePay order status check failed orderCode={} status={}", orderCode, ex.getMessage());
            return;
        }
        if (snapshotOpt == null || snapshotOpt.isEmpty()) {
            return;
        }
        SePayOrderStatusClient.SePayOrderSnapshot snapshot = snapshotOpt.get();
        if (!"CAPTURED".equalsIgnoreCase(snapshot.orderStatus()) || snapshot.amount() == null) {
            return;
        }
        if (snapshot.providerTxId() == null || snapshot.providerTxId().isBlank()) {
            return;
        }
        Runnable reconcile = () -> processVerifiedWebhook(
                snapshot.rawPayload(), orderCode, snapshot.providerTxId(), null, "PAID", snapshot.amount());
        if (transactionTemplate != null) {
            transactionTemplate.executeWithoutResult(status -> reconcile.run());
        } else {
            reconcile.run();
        }
    }

    @Transactional
    public Map<String, Boolean> handleSePayWebhook(String rawBody, String signatureHeader, String timestampHeader) {
        return handleSePayWebhook(rawBody, signatureHeader, timestampHeader, null);
    }

    @Transactional
    public Map<String, Boolean> handleSePayWebhook(String rawBody, String signatureHeader, String timestampHeader, String xSecretKey) {
        String authMode = verifyWebhookAuth(rawBody, signatureHeader, timestampHeader, xSecretKey);

        JsonNode root;
        try {
            root = jsonMapper.readTree(rawBody);
        } catch (Exception ex) {
            throw new BadRequestException("INVALID_WEBHOOK_PAYLOAD", "Dữ liệu webhook không hợp lệ.", null);
        }

        SePayWebhookPayload payload = parseWebhookPayload(root);

        log.info("SePay webhook received authMode={} orderCode={} providerTxId={} status={} amount={}",
                authMode, payload.orderCode(), payload.providerTxId(), payload.statusStr(), payload.amount());

        if (payload.orderCode() != null) {
            MDC.put("orderCode", payload.orderCode());
        }
        try {
            if (payload.ignored()) {
                log.info("SePay webhook ignored authMode={} orderCode={} providerTxId={}",
                        authMode, payload.orderCode(), payload.providerTxId());
                return Map.of("success", true);
            }
            if (payload.orderCode() == null || payload.providerTxId() == null || payload.amount() == null) {
                throw new BadRequestException("INVALID_WEBHOOK_PAYLOAD", "Thiếu thông tin bắt buộc trong webhook SePay.", null);
            }
            return processVerifiedWebhook(
                    rawBody, payload.orderCode(), payload.providerTxId(), payload.merchantRequestId(),
                    payload.statusStr(), payload.amount());
        } finally {
            MDC.remove("orderCode");
        }
    }

    private Map<String, Boolean> processVerifiedWebhook(
            String rawBody,
            String orderCode,
            String providerTxId,
            String merchantRequestId,
            String statusStr,
            BigDecimal webhookAmount
    ) {
        // Hỗ trợ invoice code phần còn lại pre-order: {orderCode}-BAL
        String baseOrderCode = orderCode != null && orderCode.endsWith("-BAL")
                ? orderCode.substring(0, orderCode.length() - 4)
                : orderCode;
        // Khóa bi quan dòng đơn hàng chống race condition với job hết hạn TTL
        LockedOrderRow orderRow = jdbcClient.sql("""
                SELECT id, order_code, status, payment_status, total_amount, user_id, guest_email
                FROM orders
                WHERE order_code = :orderCode
                FOR UPDATE
                """)
                .param("orderCode", baseOrderCode)
                .query((rs, rowNum) -> new LockedOrderRow(
                        rs.getLong("id"),
                        rs.getString("order_code"),
                        rs.getString("status"),
                        rs.getString("payment_status"),
                        rs.getBigDecimal("total_amount"),
                        rs.getObject("user_id", Long.class),
                        rs.getString("guest_email")
                ))
                .optional()
                .orElseThrow(() -> new NotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng cho webhook."));

        // Dưới khóa FOR UPDATE trên đơn hàng, kiểm tra idempotency trước khi insert để tránh đánh dấu rollback-only
        if (paymentTransactionRepository.existsByProviderAndProviderTransactionId(PaymentMethod.SEPAY, providerTxId)) {
            log.info("Duplicate SePay webhook ignored for orderCode={} providerTxId={}", orderCode, providerTxId);
            return Map.of("success", true);
        }

        PaymentTransaction pendingTx = resolvePendingTransaction(orderRow.id(), merchantRequestId);
        BigDecimal expectedAmount = (pendingTx != null && pendingTx.getAmount() != null)
                ? pendingTx.getAmount()
                : orderRow.totalAmount();

        boolean isFailure = statusStr != null && ("FAILED".equalsIgnoreCase(statusStr) || "CANCELLED".equalsIgnoreCase(statusStr));
        boolean amountMatches = webhookAmount.compareTo(expectedAmount) == 0;
        boolean lateWebhook = "CANCELLED".equals(orderRow.status()) || "REJECTED".equals(orderRow.status());

        PaymentTransactionStatus txStatus;
        if (isFailure) {
            txStatus = PaymentTransactionStatus.FAILED;
        } else if (!amountMatches) {
            txStatus = PaymentTransactionStatus.AMOUNT_MISMATCH;
        } else {
            txStatus = PaymentTransactionStatus.SUCCEEDED;
        }

        PaymentTransaction savedTx;
        try {
            PaymentTransaction tx = pendingTx;

            if (tx != null && tx.getProviderTransactionId() == null) {
                tx.setProviderTransactionId(providerTxId);
                tx.setAmount(webhookAmount);
                tx.setStatus(txStatus);
                tx.setRawPayload(rawBody);
                if (txStatus == PaymentTransactionStatus.SUCCEEDED) {
                    tx.setPaidAt(Instant.now(clock));
                }
                savedTx = paymentTransactionRepository.saveAndFlush(tx);
            } else {
                PaymentTransaction newTx = PaymentTransaction.builder()
                        .orderId(orderRow.id())
                        .orderCode(orderRow.orderCode())
                        .provider(PaymentMethod.SEPAY)
                        .type(PaymentTransactionType.PAYMENT)
                        .providerTransactionId(providerTxId)
                        .amount(webhookAmount)
                        .currency("VND")
                        .status(txStatus)
                        .rawPayload(rawBody)
                        .paidAt(txStatus == PaymentTransactionStatus.SUCCEEDED ? Instant.now(clock) : null)
                        .build();
                savedTx = paymentTransactionRepository.saveAndFlush(newTx);
            }
        } catch (DataIntegrityViolationException ex) {
            // Idempotent: webhook trùng (provider, provider_transaction_id) -> trả 200 thành công
            log.info("Duplicate SePay webhook ignored for orderCode={} providerTxId={}", orderCode, providerTxId);
            return Map.of("success", true);
        }

        if (txStatus == PaymentTransactionStatus.SUCCEEDED) {
            BigDecimal cumulativePaid = paymentTransactionRepository.sumSucceededPaymentsByOrderId(orderRow.id());
            if (cumulativePaid == null) {
                cumulativePaid = BigDecimal.ZERO;
            }
            boolean fullyPaid = cumulativePaid.compareTo(orderRow.totalAmount()) >= 0;
            // Đồng bộ trong cùng transaction để order cập nhật payment_status = PAID/PARTIALLY_PAID
            eventPublisher.publishEvent(new PaymentWebhookVerifiedEvent(
                    orderRow.id(),
                    orderRow.orderCode(),
                    savedTx.getId(),
                    webhookAmount,
                    lateWebhook,
                    fullyPaid
            ));
            eventPublisher.publishEvent(new PaymentOutcomeEvent(
                    orderRow.id(),
                    orderRow.orderCode(),
                    orderRow.userId(),
                    orderRow.guestEmail(),
                    true,
                    webhookAmount,
                    lateWebhook
                            ? "Thanh toán SePay đến sau khi đơn đã hủy quá hạn — đơn đã được đưa vào hàng đợi hoàn tiền."
                            : "Thanh toán SePay thành công cho đơn hàng " + orderRow.orderCode() + "."
            ));
        } else if (txStatus == PaymentTransactionStatus.FAILED) {
            eventPublisher.publishEvent(new PaymentOutcomeEvent(
                    orderRow.id(),
                    orderRow.orderCode(),
                    orderRow.userId(),
                    orderRow.guestEmail(),
                    false,
                    webhookAmount,
                    "Thanh toán SePay không thành công cho đơn hàng " + orderRow.orderCode() + "."
            ));
        } else {
            log.warn("SePay webhook AMOUNT_MISMATCH for orderCode={} expected={} actual={}",
                    orderCode, expectedAmount, webhookAmount);
        }

        return Map.of("success", true);
    }

    private PaymentTransaction resolvePendingTransaction(Long orderId, String merchantRequestId) {
        if (merchantRequestId != null) {
            PaymentTransaction byMerchantReq = paymentTransactionRepository
                    .findByMerchantRequestId(merchantRequestId)
                    .orElse(null);
            if (byMerchantReq != null) {
                return byMerchantReq;
            }
        }
        PaymentTransaction pending = paymentTransactionRepository
                .findFirstByOrderIdAndStatusOrderByIdDesc(orderId, PaymentTransactionStatus.PENDING)
                .orElse(null);
        if (pending != null) {
            return pending;
        }
        return paymentTransactionRepository
                .findFirstByOrderIdAndTypeAndStatusOrderByCreatedAtDesc(
                        orderId, PaymentTransactionType.PAYMENT, PaymentTransactionStatus.INITIATED)
                .orElse(null);
    }

    private String verifyWebhookAuth(String rawBody, String signatureHeader, String timestampHeader, String xSecretKey) {
        boolean hasHmac = signatureHeader != null && !signatureHeader.isBlank()
                && timestampHeader != null && !timestampHeader.isBlank();
        if (hasHmac) {
            verifyHmacSignature(rawBody, signatureHeader, timestampHeader);
            return "HMAC";
        }
        if (xSecretKey != null && !xSecretKey.isBlank()) {
            if (!HmacSigner.constantTimeEquals(sePayProperties.secretKey(), xSecretKey.trim())) {
                throw new UnauthorizedException("INVALID_WEBHOOK_SIGNATURE", "Xác thực webhook SePay không hợp lệ.");
            }
            return "SECRET_KEY";
        }
        throw new UnauthorizedException("INVALID_WEBHOOK_SIGNATURE", "Thiếu chữ ký hoặc thời gian xác thực webhook.");
    }

    private void verifyHmacSignature(String rawBody, String signatureHeader, String timestampHeader) {
        long timestampSeconds;
        try {
            timestampSeconds = Long.parseLong(timestampHeader.trim());
        } catch (NumberFormatException ex) {
            throw new UnauthorizedException("INVALID_WEBHOOK_SIGNATURE", "Định dạng X-SePay-Timestamp không hợp lệ.");
        }

        long nowSeconds = Instant.now(clock).getEpochSecond();
        if (Math.abs(nowSeconds - timestampSeconds) > sePayProperties.webhookToleranceSeconds()) {
            throw new UnauthorizedException("WEBHOOK_TIMESTAMP_EXPIRED", "Webhook đã quá hạn xác thực.");
        }

        String expected = "sha256=" + HmacSigner.hmacSha256Hex(
                timestampHeader.trim() + "." + (rawBody != null ? rawBody : ""),
                sePayProperties.secretKey()
        );
        if (!HmacSigner.constantTimeEquals(expected, signatureHeader.trim())) {
            throw new UnauthorizedException("INVALID_WEBHOOK_SIGNATURE", "Chữ ký webhook SePay không hợp lệ.");
        }
    }

    private record SePayWebhookPayload(
            String orderCode,
            String providerTxId,
            String merchantRequestId,
            String statusStr,
            BigDecimal amount,
            boolean ignored
    ) {
    }

    private static String firstNonNullText(String... values) {
        for (String value : values) {
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private static BigDecimal firstNonNullDecimal(BigDecimal... values) {
        for (BigDecimal value : values) {
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private static boolean containsAnyIgnoreCase(String value, String... tokens) {
        if (value == null) {
            return false;
        }
        String upper = value.toUpperCase();
        for (String token : tokens) {
            if (upper.contains(token)) {
                return true;
            }
        }
        return false;
    }

    private static boolean equalsAnyIgnoreCase(String value, String... expectedValues) {
        if (value == null) {
            return false;
        }
        for (String expected : expectedValues) {
            if (expected.equalsIgnoreCase(value)) {
                return true;
            }
        }
        return false;
    }

    private static SePayWebhookPayload parseWebhookPayload(JsonNode root) {
        if (root.has("order") || root.has("notification_type")) {
            JsonNode orderNode = root.get("order");
            JsonNode txNode = root.get("transaction");
            String notificationType = textField(root, "notification_type");
            String orderStatus = orderNode != null ? textField(orderNode, "order_status") : null;
            String txStatus = txNode != null ? textField(txNode, "transaction_status") : null;

            String orderCode = orderNode != null ? textField(orderNode, "order_invoice_number") : null;
            String providerTxId = firstNonNullText(
                    txNode != null ? textField(txNode, "transaction_id") : null,
                    txNode != null ? textField(txNode, "id") : null,
                    orderNode != null ? textField(orderNode, "id") : null);
            BigDecimal amount = firstNonNullDecimal(
                    txNode != null ? decimalField(txNode, "transaction_amount") : null,
                    orderNode != null ? decimalField(orderNode, "order_amount") : null);

            boolean paid = equalsAnyIgnoreCase(notificationType, "ORDER_PAID")
                    || equalsAnyIgnoreCase(orderStatus, "CAPTURED")
                    || equalsAnyIgnoreCase(txStatus, "APPROVED");
            boolean failed = containsAnyIgnoreCase(notificationType, "FAIL", "CANCEL", "VOID", "DECLIN")
                    || equalsAnyIgnoreCase(orderStatus, "FAILED", "CANCELLED", "DECLINED", "VOIDED")
                    || equalsAnyIgnoreCase(txStatus, "FAILED", "CANCELLED", "DECLINED", "VOIDED");

            if (failed) {
                return new SePayWebhookPayload(orderCode, providerTxId, null, "FAILED", amount, false);
            }
            if (paid) {
                return new SePayWebhookPayload(orderCode, providerTxId, null, "PAID", amount, false);
            }
            return new SePayWebhookPayload(orderCode, providerTxId, null, null, amount, true);
        }
        return new SePayWebhookPayload(
                textField(root, "order_invoice_number"),
                textField(root, "id"),
                textField(root, "merchant_request_id"),
                textField(root, "status"),
                decimalField(root, "amount"),
                false);
    }

    private static String textField(JsonNode node, String field) {
        if (node == null) {
            return null;
        }
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        String text = value.asString();
        return text == null || text.isBlank() ? null : text.trim();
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

    private record OrderPaymentRow(
            Long id,
            String orderCode,
            Long userId,
            PaymentMethod paymentMethod,
            PaymentStatus paymentStatus,
            BigDecimal totalAmount
    ) {
    }

    private record LockedOrderRow(
            Long id,
            String orderCode,
            String status,
            String paymentStatus,
            BigDecimal totalAmount,
            Long userId,
            String guestEmail
    ) {
    }
}
