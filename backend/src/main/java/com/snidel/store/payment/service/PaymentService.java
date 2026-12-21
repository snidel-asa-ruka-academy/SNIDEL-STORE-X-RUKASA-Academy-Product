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
import com.snidel.store.shared.config.SePayProperties;
import com.snidel.store.shared.event.PaymentOutcomeEvent;
import com.snidel.store.shared.event.PaymentWebhookVerifiedEvent;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.ConflictException;
import com.snidel.store.shared.exception.NotFoundException;
import com.snidel.store.shared.exception.UnauthorizedException;
import com.snidel.store.shared.util.Texts;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentService implements PaymentApi {

    private final PaymentTransactionRepository paymentTransactionRepository;
    private final PaymentStrategyFactory strategyFactory;
    private final SePayProperties sePayProperties;
    private final IdentityApi identityApi;
    private final JdbcClient jdbcClient;
    private final ApplicationEventPublisher eventPublisher;
    private final JsonMapper jsonMapper;
    private final Clock clock;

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

    @Transactional(readOnly = true)
    public PaymentStatusResponse getPaymentStatus(String firebaseUid, String orderCode) {
        AuthenticatedUser user = identityApi.requireActiveUser(firebaseUid);
        OrderPaymentRow row = jdbcClient.sql("""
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

        boolean isPrivileged = "STAFF".equals(user.role()) || "ADMIN".equals(user.role());
        if (!isPrivileged && (row.userId() == null || !row.userId().equals(user.id()))) {
            throw new NotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng.");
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

    @Transactional
    public Map<String, Boolean> handleSePayWebhook(String rawBody, String signatureHeader, String timestampHeader) {
        verifyWebhookSignature(rawBody, signatureHeader, timestampHeader);

        JsonNode root;
        try {
            root = jsonMapper.readTree(rawBody);
        } catch (Exception ex) {
            throw new BadRequestException("INVALID_WEBHOOK_PAYLOAD", "Dữ liệu webhook không hợp lệ.", null);
        }

        String orderCode = textField(root, "order_invoice_number");
        String providerTxId = textField(root, "id");
        String merchantRequestId = textField(root, "merchant_request_id");
        String statusStr = textField(root, "status");
        BigDecimal webhookAmount = decimalField(root, "amount");

        if (orderCode == null || providerTxId == null || webhookAmount == null) {
            throw new BadRequestException("INVALID_WEBHOOK_PAYLOAD", "Thiếu thông tin bắt buộc trong webhook SePay.", null);
        }

        MDC.put("orderCode", orderCode);
        try {
            return processVerifiedWebhook(
                    rawBody, orderCode, providerTxId, merchantRequestId, statusStr, webhookAmount);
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
        // Khóa bi quan dòng đơn hàng chống race condition với job hết hạn TTL
        LockedOrderRow orderRow = jdbcClient.sql("""
                SELECT id, order_code, status, payment_status, total_amount, user_id, guest_email
                FROM orders
                WHERE order_code = :orderCode
                FOR UPDATE
                """)
                .param("orderCode", orderCode)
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

        boolean isFailure = statusStr != null && ("FAILED".equalsIgnoreCase(statusStr) || "CANCELLED".equalsIgnoreCase(statusStr));
        boolean amountMatches = webhookAmount.compareTo(orderRow.totalAmount()) == 0;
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
            PaymentTransaction tx = (merchantRequestId != null)
                    ? paymentTransactionRepository.findByMerchantRequestId(merchantRequestId).orElse(null)
                    : null;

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
            // Đồng bộ trong cùng transaction để order cập nhật payment_status = PAID (giữ DAG không vòng lặp)
            eventPublisher.publishEvent(new PaymentWebhookVerifiedEvent(
                    orderRow.id(),
                    orderRow.orderCode(),
                    savedTx.getId(),
                    webhookAmount,
                    lateWebhook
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
                    orderCode, orderRow.totalAmount(), webhookAmount);
        }

        return Map.of("success", true);
    }

    private void verifyWebhookSignature(String rawBody, String signatureHeader, String timestampHeader) {
        if (signatureHeader == null || signatureHeader.isBlank()
                || timestampHeader == null || timestampHeader.isBlank()) {
            throw new UnauthorizedException("INVALID_WEBHOOK_SIGNATURE", "Thiếu chữ ký hoặc thời gian xác thực webhook.");
        }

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

    private static String textField(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        String text = value.asString();
        return text == null || text.isBlank() ? null : text.trim();
    }

    private static BigDecimal decimalField(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        try {
            return new BigDecimal(value.asString().trim());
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
