package com.snidel.store.loyalty.service;

import com.snidel.store.audit.service.AuditLogService;
import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.loyalty.api.LoyaltyApi;
import com.snidel.store.loyalty.dto.response.LoyaltyOverviewResponse;
import com.snidel.store.loyalty.dto.response.LoyaltyTxResponse;
import com.snidel.store.loyalty.entity.LoyaltyAccount;
import com.snidel.store.loyalty.entity.LoyaltyTierConfig;
import com.snidel.store.loyalty.entity.LoyaltyTransaction;
import com.snidel.store.loyalty.entity.StoreCreditTransaction;
import com.snidel.store.loyalty.repository.LoyaltyAccountRepository;
import com.snidel.store.loyalty.repository.LoyaltyTierConfigRepository;
import com.snidel.store.loyalty.repository.LoyaltyTransactionRepository;
import com.snidel.store.loyalty.repository.StoreCreditTransactionRepository;
import com.snidel.store.notification.channel.NotificationChannelFactory;
import com.snidel.store.notification.domain.NotificationType;
import com.snidel.store.shared.dto.PageResponse;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.ConflictException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class LoyaltyService implements LoyaltyApi {

    public static final int POINTS_PER_REDEEM_UNIT = 100;
    public static final BigDecimal REDEEM_UNIT_VALUE_VND = new BigDecimal("50000");
    public static final BigDecimal VND_PER_BASE_POINT = new BigDecimal("10000");

    private static final List<LoyaltyTierConfig> DEFAULT_TIERS = List.of(
            LoyaltyTierConfig.builder()
                    .tierCode("SILVER").displayName("Silver")
                    .minLifetimeSpend(BigDecimal.ZERO)
                    .pointsMultiplier(new BigDecimal("1.00"))
                    .earlyAccessHours(0).freeShipping(false).displayOrder(1).build(),
            LoyaltyTierConfig.builder()
                    .tierCode("GOLD").displayName("Gold")
                    .minLifetimeSpend(new BigDecimal("10000000"))
                    .pointsMultiplier(new BigDecimal("1.50"))
                    .earlyAccessHours(1).freeShipping(false).displayOrder(2).build(),
            LoyaltyTierConfig.builder()
                    .tierCode("MUSE_VIP").displayName("Muse VIP")
                    .minLifetimeSpend(new BigDecimal("25000000"))
                    .pointsMultiplier(new BigDecimal("2.00"))
                    .earlyAccessHours(2).freeShipping(true).displayOrder(3).build()
    );

    private final LoyaltyAccountRepository accountRepository;
    private final LoyaltyTierConfigRepository tierConfigRepository;
    private final LoyaltyTransactionRepository loyaltyTxRepository;
    private final StoreCreditTransactionRepository creditTxRepository;
    private final IdentityApi identityApi;
    private final NotificationChannelFactory notificationChannelFactory;
    private final AuditLogService auditLogService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public LoyaltyOverviewResponse getMyOverview(String firebaseUid) {
        AuthenticatedUser user = identityApi.requireActiveUser(firebaseUid);
        return buildOverview(user.id());
    }

    @Transactional(readOnly = true)
    public LoyaltyOverviewResponse getAdminCustomerOverview(Long userId) {
        return buildOverview(userId);
    }

    @Transactional(readOnly = true)
    public PageResponse<LoyaltyTxResponse> getMyTransactions(String firebaseUid, String type, int page, int size) {
        AuthenticatedUser user = identityApi.requireActiveUser(firebaseUid);
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 50);
        if ("CREDIT".equalsIgnoreCase(type)) {
            Page<LoyaltyTxResponse> p = creditTxRepository
                    .findByUserIdOrderByCreatedAtDescIdDesc(user.id(), PageRequest.of(safePage, safeSize))
                    .map(tx -> new LoyaltyTxResponse(
                            tx.getId(), tx.getTxType(), tx.getAmountDelta(),
                            tx.getBalanceAfter(), tx.getReferenceCode(), tx.getNote(), tx.getCreatedAt()));
            return PageResponse.from(p);
        }
        Page<LoyaltyTxResponse> p = loyaltyTxRepository
                .findByUserIdOrderByCreatedAtDescIdDesc(user.id(), PageRequest.of(safePage, safeSize))
                .map(tx -> new LoyaltyTxResponse(
                        tx.getId(), tx.getTxType(), BigDecimal.valueOf(tx.getPointsDelta()),
                        BigDecimal.valueOf(tx.getBalanceAfter()), tx.getReferenceCode(), tx.getNote(), tx.getCreatedAt()));
        return PageResponse.from(p);
    }

    @Transactional
    public LoyaltyOverviewResponse redeemPoints(String firebaseUid, int requestedPoints) {
        AuthenticatedUser user = identityApi.requireActiveUser(firebaseUid);
        if (requestedPoints < POINTS_PER_REDEEM_UNIT || requestedPoints % POINTS_PER_REDEEM_UNIT != 0) {
            throw new BadRequestException(
                    "INVALID_REDEEM_POINTS",
                    "Số điểm quy đổi phải là bội số của " + POINTS_PER_REDEEM_UNIT + " điểm.",
                    "points"
            );
        }

        LoyaltyAccount account = lockOrCreateAccount(user.id());
        if (account.getPointsBalance() < requestedPoints) {
            throw new ConflictException(
                    "INSUFFICIENT_POINTS",
                    "Số dư điểm hiện tại không đủ để quy đổi."
            );
        }

        int units = requestedPoints / POINTS_PER_REDEEM_UNIT;
        BigDecimal creditGain = REDEEM_UNIT_VALUE_VND.multiply(BigDecimal.valueOf(units));
        String refCode = "RDM-" + Instant.now(clock).toEpochMilli() + "-" + user.id();

        int newPoints = account.getPointsBalance() - requestedPoints;
        BigDecimal newCredit = account.getStoreCreditBalance().add(creditGain);
        account.setPointsBalance(newPoints);
        account.setStoreCreditBalance(newCredit);
        accountRepository.save(account);

        loyaltyTxRepository.save(LoyaltyTransaction.builder()
                .userId(user.id())
                .txType(LoyaltyTransaction.TYPE_POINT_REDEEM)
                .pointsDelta(-requestedPoints)
                .balanceAfter(newPoints)
                .referenceCode(refCode)
                .note("Quy đổi " + requestedPoints + " điểm thành " + creditGain.toPlainString() + "₫ Store Credit.")
                .build());

        creditTxRepository.save(StoreCreditTransaction.builder()
                .userId(user.id())
                .txType(StoreCreditTransaction.TYPE_POINT_REDEEM)
                .amountDelta(creditGain)
                .balanceAfter(newCredit)
                .referenceCode(refCode)
                .actorUserId(user.id())
                .note("Quy đổi từ " + requestedPoints + " điểm SNIDEL Club.")
                .build());

        return buildOverview(user.id());
    }

    @Transactional
    public LoyaltyOverviewResponse adminAdjustStoreCredit(
            String actorFirebaseUid,
            Long targetUserId,
            BigDecimal amountDelta,
            String note
    ) {
        if (amountDelta == null || amountDelta.compareTo(BigDecimal.ZERO) == 0) {
            throw new BadRequestException(
                    "INVALID_AMOUNT", "Số tiền điều chỉnh phải khác 0.", "amountDelta");
        }
        String trimmedNote = note == null ? "" : note.trim();
        if (trimmedNote.isEmpty()) {
            throw new BadRequestException(
                    "NOTE_REQUIRED", "Bắt buộc nhập lý do điều chỉnh ví Store Credit.", "note");
        }

        AuthenticatedUser actor = identityApi.requireActiveUser(actorFirebaseUid);
        LoyaltyAccount account = lockOrCreateAccount(targetUserId);
        BigDecimal before = account.getStoreCreditBalance();
        BigDecimal after = before.add(amountDelta);
        if (after.compareTo(BigDecimal.ZERO) < 0) {
            throw new ConflictException(
                    "NEGATIVE_STORE_CREDIT",
                    "Không thể điều chỉnh làm âm số dư ví Store Credit."
            );
        }

        account.setStoreCreditBalance(after);
        accountRepository.save(account);

        String refCode = "ADM-" + Instant.now(clock).toEpochMilli() + "-" + targetUserId;
        creditTxRepository.save(StoreCreditTransaction.builder()
                .userId(targetUserId)
                .txType(StoreCreditTransaction.TYPE_ADMIN_ADJUST)
                .amountDelta(amountDelta)
                .balanceAfter(after)
                .referenceCode(refCode)
                .actorUserId(actor.id())
                .note(trimmedNote)
                .build());

        if (auditLogService != null) {
            auditLogService.record(
                    actorFirebaseUid,
                    "STORE_CREDIT_ADJUST",
                    "LOYALTY_ACCOUNT",
                    String.valueOf(targetUserId),
                    Map.of("storeCreditBalance", before),
                    Map.of("storeCreditBalance", after, "amountDelta", amountDelta, "note", trimmedNote)
            );
        }

        if (amountDelta.compareTo(BigDecimal.ZERO) > 0 && notificationChannelFactory != null) {
            notificationChannelFactory.dispatchAll(
                    targetUserId, null, NotificationType.STORE_CREDIT_RECEIVED,
                    "Bạn nhận được Store Credit",
                    "Ví Store Credit của bạn vừa được cộng " + amountDelta.toPlainString() + "₫. Lý do: " + trimmedNote,
                    refCode
            );
        }
        return buildOverview(targetUserId);
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal getAvailableStoreCredit(Long userId) {
        if (userId == null) {
            return BigDecimal.ZERO;
        }
        return accountRepository.findById(userId)
                .map(LoyaltyAccount::getStoreCreditBalance)
                .orElse(BigDecimal.ZERO);
    }

    @Override
    @Transactional
    public BigDecimal spendStoreCreditForOrder(Long userId, BigDecimal requestedMaxAmount, String orderCode) {
        if (userId == null || requestedMaxAmount == null || requestedMaxAmount.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }
        if (creditTxRepository.existsByUserIdAndTxTypeAndReferenceCode(
                userId, StoreCreditTransaction.TYPE_CHECKOUT_SPEND, orderCode)) {
            return BigDecimal.ZERO;
        }
        LoyaltyAccount account = lockOrCreateAccount(userId);
        BigDecimal balance = account.getStoreCreditBalance();
        if (balance.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal spend = balance.min(requestedMaxAmount).setScale(0, RoundingMode.DOWN);
        if (spend.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal newBalance = balance.subtract(spend);
        account.setStoreCreditBalance(newBalance);
        accountRepository.save(account);

        creditTxRepository.save(StoreCreditTransaction.builder()
                .userId(userId)
                .txType(StoreCreditTransaction.TYPE_CHECKOUT_SPEND)
                .amountDelta(spend.negate())
                .balanceAfter(newBalance)
                .referenceCode(orderCode)
                .actorUserId(userId)
                .note("Thanh toán đơn hàng " + orderCode + " bằng ví Store Credit.")
                .build());
        return spend;
    }

    @Override
    @Transactional
    public void refundStoreCreditForOrder(Long userId, BigDecimal amount, String orderCode, String note) {
        if (userId == null || amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        creditStoreCredit(
                userId,
                amount,
                StoreCreditTransaction.TYPE_CHECKOUT_REFUND,
                orderCode,
                null,
                note != null ? note : "Hoàn Store Credit từ đơn hàng đã hủy " + orderCode + "."
        );
    }

    @Override
    @Transactional
    public void creditStoreCredit(
            Long userId,
            BigDecimal amount,
            String txType,
            String referenceCode,
            Long actorUserId,
            String note
    ) {
        if (userId == null || amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        if (creditTxRepository.existsByUserIdAndTxTypeAndReferenceCode(userId, txType, referenceCode)) {
            return;
        }
        LoyaltyAccount account = lockOrCreateAccount(userId);
        BigDecimal newBalance = account.getStoreCreditBalance().add(amount.setScale(0, RoundingMode.HALF_UP));
        account.setStoreCreditBalance(newBalance);
        accountRepository.save(account);

        creditTxRepository.save(StoreCreditTransaction.builder()
                .userId(userId)
                .txType(txType)
                .amountDelta(amount.setScale(0, RoundingMode.HALF_UP))
                .balanceAfter(newBalance)
                .referenceCode(referenceCode)
                .actorUserId(actorUserId)
                .note(note)
                .build());

        if (notificationChannelFactory != null) {
            NotificationType type = StoreCreditTransaction.TYPE_REFERRAL_REWARD.equals(txType)
                    ? NotificationType.REFERRAL_REWARDED
                    : NotificationType.STORE_CREDIT_RECEIVED;
            String title = type == NotificationType.REFERRAL_REWARDED
                    ? "Thưởng giới thiệu Lookbook"
                    : "Ví Store Credit vừa được cộng tiền";
            notificationChannelFactory.dispatchAll(
                    userId, null, type, title,
                    "Bạn vừa nhận " + amount.setScale(0, RoundingMode.HALF_UP).toPlainString()
                            + "₫ vào ví Store Credit. " + (note != null ? note : ""),
                    referenceCode
            );
        }
    }

    @Override
    @Transactional
    public int awardPointsForCompletedOrder(Long userId, String orderCode, BigDecimal totalAmount, BigDecimal shippingFee) {
        if (userId == null || orderCode == null || orderCode.isBlank()) {
            return 0;
        }
        if (loyaltyTxRepository.existsByUserIdAndTxTypeAndReferenceCode(
                userId, LoyaltyTransaction.TYPE_ORDER_EARN, orderCode)) {
            return 0;
        }

        // CHỐT CHẶN F04: Clamp >= 0 để không âm lifetime_spend khi trả 100% bằng Store Credit
        BigDecimal safeTotal = totalAmount != null ? totalAmount : BigDecimal.ZERO;
        BigDecimal safeShipping = shippingFee != null ? shippingFee : BigDecimal.ZERO;
        BigDecimal effectiveSpend = safeTotal.subtract(safeShipping).max(BigDecimal.ZERO);

        LoyaltyAccount account = lockOrCreateAccount(userId);
        List<LoyaltyTierConfig> tiers = loadTiers();
        LoyaltyTierConfig currentTier = resolveTier(tiers, account.getLifetimeSpend());

        int basePoints = effectiveSpend.divide(VND_PER_BASE_POINT, 0, RoundingMode.DOWN).intValue();
        int earnedPoints = BigDecimal.valueOf(basePoints)
                .multiply(currentTier.getPointsMultiplier())
                .setScale(0, RoundingMode.DOWN)
                .intValue();

        String previousTierCode = account.getTier();
        BigDecimal newLifetime = account.getLifetimeSpend().add(effectiveSpend);
        LoyaltyTierConfig newTier = resolveTier(tiers, newLifetime);
        int newPointsBalance = account.getPointsBalance() + earnedPoints;

        account.setLifetimeSpend(newLifetime);
        account.setTier(newTier.getTierCode());
        account.setPointsBalance(newPointsBalance);
        accountRepository.save(account);

        loyaltyTxRepository.save(LoyaltyTransaction.builder()
                .userId(userId)
                .txType(LoyaltyTransaction.TYPE_ORDER_EARN)
                .pointsDelta(earnedPoints)
                .balanceAfter(newPointsBalance)
                .referenceCode(orderCode)
                .note("Tích điểm từ đơn hàng hoàn tất " + orderCode + " (" + currentTier.getDisplayName() + ").")
                .build());

        if (!newTier.getTierCode().equals(previousTierCode) && notificationChannelFactory != null) {
            notificationChannelFactory.dispatchAll(
                    userId, null, NotificationType.LOYALTY_TIER_UP,
                    "Chúc mừng lên hạng " + newTier.getDisplayName(),
                    "Bạn đã đạt hạng thành viên " + newTier.getDisplayName()
                            + " tại SNIDEL Club với hệ số tích điểm " + newTier.getPointsMultiplier() + "x.",
                    newTier.getTierCode()
            );
        }
        return earnedPoints;
    }

    private LoyaltyAccount lockOrCreateAccount(Long userId) {
        return accountRepository.findByUserIdForUpdate(userId)
                .orElseGet(() -> accountRepository.saveAndFlush(LoyaltyAccount.builder()
                        .userId(userId)
                        .tier("SILVER")
                        .lifetimeSpend(BigDecimal.ZERO)
                        .pointsBalance(0)
                        .storeCreditBalance(BigDecimal.ZERO)
                        .build()));
    }

    private LoyaltyOverviewResponse buildOverview(Long userId) {
        LoyaltyAccount account = accountRepository.findById(userId)
                .orElseGet(() -> LoyaltyAccount.builder()
                        .userId(userId)
                        .tier("SILVER")
                        .lifetimeSpend(BigDecimal.ZERO)
                        .pointsBalance(0)
                        .storeCreditBalance(BigDecimal.ZERO)
                        .build());
        List<LoyaltyTierConfig> tiers = loadTiers();
        LoyaltyTierConfig current = resolveTier(tiers, account.getLifetimeSpend());
        LoyaltyTierConfig next = tiers.stream()
                .filter(t -> t.getMinLifetimeSpend().compareTo(current.getMinLifetimeSpend()) > 0)
                .findFirst()
                .orElse(null);
        BigDecimal toNext = next != null
                ? next.getMinLifetimeSpend().subtract(account.getLifetimeSpend()).max(BigDecimal.ZERO)
                : BigDecimal.ZERO;

        return new LoyaltyOverviewResponse(
                current.getTierCode(),
                current.getDisplayName(),
                account.getLifetimeSpend(),
                account.getPointsBalance(),
                account.getStoreCreditBalance(),
                current.getPointsMultiplier(),
                current.getEarlyAccessHours(),
                current.isFreeShipping(),
                next != null ? next.getTierCode() : null,
                next != null ? next.getDisplayName() : null,
                toNext,
                POINTS_PER_REDEEM_UNIT,
                REDEEM_UNIT_VALUE_VND,
                account.getUpdatedAt()
        );
    }

    private List<LoyaltyTierConfig> loadTiers() {
        List<LoyaltyTierConfig> dbTiers = tierConfigRepository.findAllByOrderByDisplayOrderAsc();
        return (dbTiers == null || dbTiers.isEmpty()) ? DEFAULT_TIERS : dbTiers;
    }

    private static LoyaltyTierConfig resolveTier(List<LoyaltyTierConfig> tiers, BigDecimal lifetimeSpend) {
        BigDecimal safe = lifetimeSpend != null ? lifetimeSpend : BigDecimal.ZERO;
        LoyaltyTierConfig matched = tiers.get(0);
        for (LoyaltyTierConfig tier : tiers) {
            if (safe.compareTo(tier.getMinLifetimeSpend()) >= 0) {
                matched = tier;
            }
        }
        return matched;
    }
}
