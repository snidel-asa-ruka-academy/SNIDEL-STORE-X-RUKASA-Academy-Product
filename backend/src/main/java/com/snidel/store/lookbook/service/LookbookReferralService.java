package com.snidel.store.lookbook.service;

import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.lookbook.dto.request.RecordLookbookReferralRequest;
import com.snidel.store.lookbook.dto.response.LookbookReferralResponse;
import com.snidel.store.lookbook.entity.LookbookReferral;
import com.snidel.store.lookbook.entity.UserLookbook;
import com.snidel.store.lookbook.repository.LookbookReferralRepository;
import com.snidel.store.lookbook.repository.UserLookbookRepository;
import com.snidel.store.loyalty.api.LoyaltyApi;
import com.snidel.store.loyalty.entity.StoreCreditTransaction;
import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.order.entity.Order;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.ForbiddenException;
import com.snidel.store.shared.exception.NotFoundException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

@Service
public class LookbookReferralService {

    public static final BigDecimal REFERRAL_REWARD_CREDIT_VND = new BigDecimal("100000");
    public static final BigDecimal MIN_ORDER_SUBTOTAL_VND = new BigDecimal("1000000");

    private final LookbookReferralRepository referralRepository;
    private final UserLookbookRepository lookbookRepository;
    private final OrderRepository orderRepository;
    private final IdentityApi identityApi;
    private final LoyaltyApi loyaltyApi;

    @Autowired
    public LookbookReferralService(
            LookbookReferralRepository referralRepository,
            UserLookbookRepository lookbookRepository,
            OrderRepository orderRepository,
            IdentityApi identityApi,
            LoyaltyApi loyaltyApi
    ) {
        this.referralRepository = referralRepository;
        this.lookbookRepository = lookbookRepository;
        this.orderRepository = orderRepository;
        this.identityApi = identityApi;
        this.loyaltyApi = loyaltyApi;
    }

    public LookbookReferralService(
            LookbookReferralRepository referralRepository,
            UserLookbookRepository lookbookRepository,
            OrderRepository orderRepository,
            IdentityApi identityApi
    ) {
        this(referralRepository, lookbookRepository, orderRepository, identityApi, null);
    }

    @Transactional
    public LookbookReferralResponse record(String firebaseUid, RecordLookbookReferralRequest request) {
        AuthenticatedUser user = identityApi.requireActiveUser(firebaseUid);
        String shareSlug = request.shareSlug().trim();
        String orderCode = request.orderCode().trim();

        UserLookbook lookbook = lookbookRepository.findByShareSlug(shareSlug)
                .filter(UserLookbook::isPublic)
                .orElseThrow(() -> new NotFoundException("LOOKBOOK_NOT_FOUND", "Không tìm thấy lookbook."));
        Order order = orderRepository.findByOrderCode(orderCode)
                .orElseThrow(() -> new NotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng."));

        if (!Objects.equals(order.getUserId(), user.id())) {
            throw new ForbiddenException("FORBIDDEN", "Bạn không có quyền sử dụng đơn hàng này.");
        }

        OrderStatus status = order.getStatus();
        if (status == OrderStatus.CANCELLED || status == OrderStatus.REJECTED || status == OrderStatus.DELIVERY_FAILED) {
            throw new BadRequestException(
                    "ORDER_NOT_ELIGIBLE",
                    "Đơn hàng đã hủy hoặc không đủ điều kiện để ghi nhận giới thiệu.",
                    "orderCode"
            );
        }

        if (Objects.equals(order.getUserId(), lookbook.getUserId())) {
            throw new BadRequestException("SELF_REFERRAL", "Không thể ghi nhận giới thiệu từ chính đơn hàng của chủ lookbook.", "orderCode");
        }

        return referralRepository.findByShareSlugAndOrderCode(shareSlug, orderCode)
                .map(LookbookReferralService::toResponse)
                .orElseGet(() -> createReferral(lookbook, order, shareSlug, orderCode));
    }

    @Transactional(readOnly = true)
    public List<LookbookReferralResponse> getMine(String firebaseUid) {
        AuthenticatedUser user = identityApi.requireActiveUser(firebaseUid);
        List<Long> lookbookIds = lookbookRepository.findByUserIdOrderByCreatedAtDescIdDesc(user.id()).stream()
                .map(UserLookbook::getId)
                .toList();
        if (lookbookIds.isEmpty()) {
            return List.of();
        }
        return referralRepository.findByLookbookIdInOrderByCreatedAtDescIdDesc(lookbookIds).stream()
                .map(LookbookReferralService::toResponse)
                .toList();
    }

    @Transactional
    public void settleForCompletedOrder(Order order) {
        if (order == null || order.getOrderCode() == null) {
            return;
        }
        List<LookbookReferral> pending = referralRepository.findByOrderCodeAndStatus(
                order.getOrderCode(), LookbookReferral.STATUS_PENDING_COMPLETION);
        for (LookbookReferral referral : pending) {
            applyCompletionSettlement(referral, order);
        }
    }

    @Transactional
    public void voidForFailedOrder(String orderCode) {
        if (orderCode == null) {
            return;
        }
        List<LookbookReferral> pending = referralRepository.findByOrderCodeAndStatus(
                orderCode, LookbookReferral.STATUS_PENDING_COMPLETION);
        for (LookbookReferral referral : pending) {
            referral.setStatus(LookbookReferral.STATUS_VOIDED);
            referralRepository.save(referral);
        }
    }

    private LookbookReferralResponse createReferral(
            UserLookbook lookbook,
            Order order,
            String shareSlug,
            String orderCode
    ) {
        LookbookReferral referral = LookbookReferral.builder()
                .lookbookId(lookbook.getId())
                .shareSlug(shareSlug)
                .orderCode(orderCode)
                .buyerUserId(order.getUserId())
                .rewardVoucherCode(null)
                .rewardCreditAmount(BigDecimal.ZERO)
                .status(LookbookReferral.STATUS_PENDING_COMPLETION)
                .build();
        LookbookReferral saved = referralRepository.saveAndFlush(referral);
        if (order.getStatus() == OrderStatus.COMPLETED) {
            applyCompletionSettlement(saved, order);
        }
        return toResponse(saved);
    }

    private void applyCompletionSettlement(LookbookReferral referral, Order order) {
        BigDecimal subtotal = order.getSubtotal() != null ? order.getSubtotal() : BigDecimal.ZERO;
        if (subtotal.compareTo(MIN_ORDER_SUBTOTAL_VND) < 0) {
            referral.setStatus(LookbookReferral.STATUS_INELIGIBLE_SUBTOTAL);
            referral.setRewardCreditAmount(BigDecimal.ZERO);
            referralRepository.save(referral);
            return;
        }
        UserLookbook lookbook = lookbookRepository.findById(referral.getLookbookId()).orElse(null);
        if (lookbook == null || Objects.equals(order.getUserId(), lookbook.getUserId())) {
            referral.setStatus(LookbookReferral.STATUS_VOIDED);
            referralRepository.save(referral);
            return;
        }
        referral.setStatus(LookbookReferral.STATUS_REWARDED);
        referral.setRewardCreditAmount(REFERRAL_REWARD_CREDIT_VND);
        referralRepository.save(referral);
        if (loyaltyApi != null) {
            loyaltyApi.creditStoreCredit(
                    lookbook.getUserId(),
                    REFERRAL_REWARD_CREDIT_VND,
                    StoreCreditTransaction.TYPE_REFERRAL_REWARD,
                    referral.getShareSlug() + ":" + referral.getOrderCode(),
                    null,
                    "Thưởng giới thiệu lookbook " + referral.getShareSlug() + " từ đơn " + referral.getOrderCode() + "."
            );
        }
    }

    private static LookbookReferralResponse toResponse(LookbookReferral referral) {
        return new LookbookReferralResponse(
                referral.getId(),
                referral.getShareSlug(),
                referral.getOrderCode(),
                referral.getStatus(),
                referral.getRewardVoucherCode(),
                referral.getRewardCreditAmount(),
                referral.getCreatedAt()
        );
    }
}
