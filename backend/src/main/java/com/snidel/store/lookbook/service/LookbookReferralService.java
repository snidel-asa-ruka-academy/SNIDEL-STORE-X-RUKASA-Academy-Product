package com.snidel.store.lookbook.service;

import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.lookbook.dto.request.RecordLookbookReferralRequest;
import com.snidel.store.lookbook.dto.response.LookbookReferralResponse;
import com.snidel.store.lookbook.entity.LookbookReferral;
import com.snidel.store.lookbook.entity.UserLookbook;
import com.snidel.store.lookbook.repository.LookbookReferralRepository;
import com.snidel.store.lookbook.repository.UserLookbookRepository;
import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.order.entity.Order;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.ForbiddenException;
import com.snidel.store.shared.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class LookbookReferralService {

    private static final String REWARD_VOUCHER_CODE = "WELCOME10";

    private final LookbookReferralRepository referralRepository;
    private final UserLookbookRepository lookbookRepository;
    private final OrderRepository orderRepository;
    private final IdentityApi identityApi;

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
                .rewardVoucherCode(REWARD_VOUCHER_CODE)
                .status(LookbookReferral.STATUS_REWARDED)
                .build();
        return toResponse(referralRepository.saveAndFlush(referral));
    }

    private static LookbookReferralResponse toResponse(LookbookReferral referral) {
        return new LookbookReferralResponse(
                referral.getId(),
                referral.getShareSlug(),
                referral.getOrderCode(),
                referral.getStatus(),
                referral.getRewardVoucherCode(),
                referral.getCreatedAt()
        );
    }
}
