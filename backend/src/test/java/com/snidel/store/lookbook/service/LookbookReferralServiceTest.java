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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LookbookReferralServiceTest {

    private static final String FIREBASE_UID = "fire-uid-1";
    private static final long USER_ID = 7L;
    private static final long CREATOR_ID = 9L;
    private static final String SHARE_SLUG = "my-select-abc123";
    private static final String ORDER_CODE = "ORD-2026-0001";
    private static final Instant CREATED_AT = Instant.parse("2026-12-01T10:00:00Z");

    @Mock
    private LookbookReferralRepository referralRepository;
    @Mock
    private UserLookbookRepository lookbookRepository;
    @Mock
    private OrderRepository orderRepository;
    @Mock
    private IdentityApi identityApi;

    @InjectMocks
    private LookbookReferralService service;

    private static AuthenticatedUser user() {
        return new AuthenticatedUser(USER_ID, FIREBASE_UID, "an@example.com", "Nguyen An", "CUSTOMER", false);
    }

    private static UserLookbook lookbook(long userId, boolean isPublic) {
        UserLookbook lookbook = UserLookbook.builder()
                .userId(userId)
                .shareSlug(SHARE_SLUG)
                .title("My Select")
                .isPublic(isPublic)
                .build();
        lookbook.setId(50L);
        return lookbook;
    }

    private static UserLookbook lookbook(long userId) {
        return lookbook(userId, true);
    }

    private static Order order(Long userId, OrderStatus status) {
        Order order = Order.builder()
                .orderCode(ORDER_CODE)
                .userId(userId)
                .status(status)
                .build();
        order.setId(100L);
        return order;
    }

    private static Order order(Long userId) {
        return order(userId, OrderStatus.PENDING);
    }

    private static LookbookReferral referral(String voucherCode) {
        LookbookReferral referral = LookbookReferral.builder()
                .lookbookId(50L)
                .shareSlug(SHARE_SLUG)
                .orderCode(ORDER_CODE)
                .buyerUserId(USER_ID)
                .rewardVoucherCode(voucherCode)
                .build();
        referral.setId(1L);
        referral.setCreatedAt(CREATED_AT);
        return referral;
    }

    @Test
    void record_persistsReferral() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(lookbookRepository.findByShareSlug(SHARE_SLUG)).thenReturn(Optional.of(lookbook(CREATOR_ID)));
        when(orderRepository.findByOrderCode(ORDER_CODE)).thenReturn(Optional.of(order(USER_ID)));
        when(referralRepository.findByShareSlugAndOrderCode(SHARE_SLUG, ORDER_CODE)).thenReturn(Optional.empty());
        when(referralRepository.saveAndFlush(any(LookbookReferral.class))).thenAnswer(inv -> {
            LookbookReferral saved = inv.getArgument(0);
            saved.setId(1L);
            saved.setCreatedAt(CREATED_AT);
            return saved;
        });

        LookbookReferralResponse response = service.record(FIREBASE_UID, new RecordLookbookReferralRequest(SHARE_SLUG, ORDER_CODE));

        assertThat(response.id()).isEqualTo(1L);
        assertThat(response.shareSlug()).isEqualTo(SHARE_SLUG);
        assertThat(response.orderCode()).isEqualTo(ORDER_CODE);
        assertThat(response.status()).isEqualTo("PENDING_COMPLETION");
        assertThat(response.rewardVoucherCode()).isNull();
        assertThat(response.rewardCreditAmount()).isEqualByComparingTo("0");
        assertThat(response.createdAt()).isEqualTo(CREATED_AT);
    }

    @Test
    void record_existingReferral_isIdempotent() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(lookbookRepository.findByShareSlug(SHARE_SLUG)).thenReturn(Optional.of(lookbook(CREATOR_ID)));
        when(orderRepository.findByOrderCode(ORDER_CODE)).thenReturn(Optional.of(order(USER_ID)));
        when(referralRepository.findByShareSlugAndOrderCode(SHARE_SLUG, ORDER_CODE))
                .thenReturn(Optional.of(referral("LB-REWARD-1")));

        LookbookReferralResponse response = service.record(FIREBASE_UID, new RecordLookbookReferralRequest(SHARE_SLUG, ORDER_CODE));

        assertThat(response.status()).isEqualTo("RECORDED");
        assertThat(response.rewardVoucherCode()).isEqualTo("LB-REWARD-1");
        verify(referralRepository, never()).saveAndFlush(any());
    }

    @Test
    void record_missingLookbook_returns404() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(lookbookRepository.findByShareSlug(SHARE_SLUG)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.record(FIREBASE_UID, new RecordLookbookReferralRequest(SHARE_SLUG, ORDER_CODE)))
                .isInstanceOf(NotFoundException.class)
                .extracting("code").isEqualTo("LOOKBOOK_NOT_FOUND");
        verifyNoInteractions(orderRepository, referralRepository);
    }

    @Test
    void record_missingOrder_returns404() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(lookbookRepository.findByShareSlug(SHARE_SLUG)).thenReturn(Optional.of(lookbook(CREATOR_ID)));
        when(orderRepository.findByOrderCode(ORDER_CODE)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.record(FIREBASE_UID, new RecordLookbookReferralRequest(SHARE_SLUG, ORDER_CODE)))
                .isInstanceOf(NotFoundException.class)
                .extracting("code").isEqualTo("ORDER_NOT_FOUND");
        verifyNoInteractions(referralRepository);
    }

    @Test
    void record_selfReferral_returns400() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(lookbookRepository.findByShareSlug(SHARE_SLUG)).thenReturn(Optional.of(lookbook(USER_ID)));
        when(orderRepository.findByOrderCode(ORDER_CODE)).thenReturn(Optional.of(order(USER_ID)));

        assertThatThrownBy(() -> service.record(FIREBASE_UID, new RecordLookbookReferralRequest(SHARE_SLUG, ORDER_CODE)))
                .isInstanceOf(BadRequestException.class)
                .extracting("code").isEqualTo("SELF_REFERRAL");
        verifyNoInteractions(referralRepository);
    }

    @Test
    void record_privateLookbook_returns404() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(lookbookRepository.findByShareSlug(SHARE_SLUG)).thenReturn(Optional.of(lookbook(CREATOR_ID, false)));

        assertThatThrownBy(() -> service.record(FIREBASE_UID, new RecordLookbookReferralRequest(SHARE_SLUG, ORDER_CODE)))
                .isInstanceOf(NotFoundException.class)
                .extracting("code").isEqualTo("LOOKBOOK_NOT_FOUND");
        verifyNoInteractions(orderRepository, referralRepository);
    }

    @Test
    void record_nonOwnerOrder_returns403() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(lookbookRepository.findByShareSlug(SHARE_SLUG)).thenReturn(Optional.of(lookbook(CREATOR_ID)));
        when(orderRepository.findByOrderCode(ORDER_CODE)).thenReturn(Optional.of(order(USER_ID + 1)));

        assertThatThrownBy(() -> service.record(FIREBASE_UID, new RecordLookbookReferralRequest(SHARE_SLUG, ORDER_CODE)))
                .isInstanceOf(ForbiddenException.class)
                .extracting("code").isEqualTo("FORBIDDEN");
        verifyNoInteractions(referralRepository);
    }

    @Test
    void record_ineligibleOrder_returns400() {
        for (OrderStatus status : List.of(
                OrderStatus.CANCELLED,
                OrderStatus.REJECTED,
                OrderStatus.DELIVERY_FAILED
        )) {
            when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
            when(lookbookRepository.findByShareSlug(SHARE_SLUG)).thenReturn(Optional.of(lookbook(CREATOR_ID)));
            when(orderRepository.findByOrderCode(ORDER_CODE)).thenReturn(Optional.of(order(USER_ID, status)));

            assertThatThrownBy(() -> service.record(FIREBASE_UID, new RecordLookbookReferralRequest(SHARE_SLUG, ORDER_CODE)))
                    .isInstanceOf(BadRequestException.class)
                    .extracting("code").isEqualTo("ORDER_NOT_ELIGIBLE");
        }
        verifyNoInteractions(referralRepository);
    }

    @Test
    void record_guestOrder_isRejected() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(lookbookRepository.findByShareSlug(SHARE_SLUG)).thenReturn(Optional.of(lookbook(CREATOR_ID)));
        when(orderRepository.findByOrderCode(ORDER_CODE)).thenReturn(Optional.of(order(null)));

        assertThatThrownBy(() -> service.record(FIREBASE_UID, new RecordLookbookReferralRequest(SHARE_SLUG, ORDER_CODE)))
                .isInstanceOf(ForbiddenException.class)
                .extracting("code").isEqualTo("FORBIDDEN");
        verifyNoInteractions(referralRepository);
    }

    @Test
    void getMine_returnsReferralsOfCurrentUsersLookbooks() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(lookbookRepository.findByUserIdOrderByCreatedAtDescIdDesc(USER_ID)).thenReturn(List.of(lookbook(USER_ID)));
        when(referralRepository.findByLookbookIdInOrderByCreatedAtDescIdDesc(List.of(50L)))
                .thenReturn(List.of(referral("LB-REWARD-1")));

        List<LookbookReferralResponse> result = service.getMine(FIREBASE_UID);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).shareSlug()).isEqualTo(SHARE_SLUG);
        assertThat(result.get(0).rewardVoucherCode()).isEqualTo("LB-REWARD-1");
    }

    @Test
    void getMine_withoutLookbooks_returnsEmpty() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(lookbookRepository.findByUserIdOrderByCreatedAtDescIdDesc(USER_ID)).thenReturn(List.of());

        assertThat(service.getMine(FIREBASE_UID)).isEmpty();
        verifyNoInteractions(referralRepository);
    }
}
