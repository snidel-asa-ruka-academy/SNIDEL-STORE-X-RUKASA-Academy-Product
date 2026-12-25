package com.snidel.store.lookbook.service;

import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.identity.domain.UserRole;
import com.snidel.store.lookbook.dto.request.RecordLookbookReferralRequest;
import com.snidel.store.lookbook.dto.response.LookbookReferralResponse;
import com.snidel.store.lookbook.entity.LookbookReferral;
import com.snidel.store.lookbook.entity.UserLookbook;
import com.snidel.store.lookbook.repository.LookbookReferralRepository;
import com.snidel.store.lookbook.repository.UserLookbookRepository;
import com.snidel.store.loyalty.api.LoyaltyApi;
import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.order.entity.Order;
import com.snidel.store.order.repository.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LookbookReferralSettlementTest {

    @Mock private LookbookReferralRepository referralRepository;
    @Mock private UserLookbookRepository lookbookRepository;
    @Mock private OrderRepository orderRepository;
    @Mock private IdentityApi identityApi;
    @Mock private LoyaltyApi loyaltyApi;

    private LookbookReferralService service;

    @BeforeEach
    void setUp() {
        service = new LookbookReferralService(referralRepository, lookbookRepository, orderRepository, identityApi, loyaltyApi);
    }

    @Test
    void record_onPendingOrder_storesPendingCompletionWithoutEarlyReward() {
        AuthenticatedUser buyer = new AuthenticatedUser(20L, "buyer-uid", "b@snidel.vn", "Buyer", "CUSTOMER", true);
        UserLookbook lookbook = UserLookbook.builder().userId(10L).shareSlug("asa-look").title("Look").isPublic(true).build();
        lookbook.setId(5L);
        Order order = Order.builder().orderCode("SNI-REF-1").userId(20L).status(OrderStatus.PENDING)
                .subtotal(new BigDecimal("1500000")).totalAmount(new BigDecimal("1500000")).build();

        when(identityApi.requireActiveUser("buyer-uid")).thenReturn(buyer);
        when(lookbookRepository.findByShareSlug("asa-look")).thenReturn(Optional.of(lookbook));
        when(orderRepository.findByOrderCode("SNI-REF-1")).thenReturn(Optional.of(order));
        when(referralRepository.findByShareSlugAndOrderCode("asa-look", "SNI-REF-1")).thenReturn(Optional.empty());
        when(referralRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

        LookbookReferralResponse res = service.record("buyer-uid", new RecordLookbookReferralRequest("asa-look", "SNI-REF-1"));

        assertThat(res.status()).isEqualTo(LookbookReferral.STATUS_PENDING_COMPLETION);
        assertThat(res.rewardCreditAmount()).isEqualByComparingTo("0");
        verify(loyaltyApi, never()).creditStoreCredit(any(), any(), any(), any(), any(), any());
    }

    @Test
    void settleForCompletedOrder_rewards100kWhenSubtotalMeets1M() {
        UserLookbook lookbook = UserLookbook.builder().userId(10L).shareSlug("asa-look").title("Look").isPublic(true).build();
        lookbook.setId(5L);
        LookbookReferral pending = LookbookReferral.builder()
                .lookbookId(5L).shareSlug("asa-look").orderCode("SNI-REF-2").buyerUserId(20L)
                .status(LookbookReferral.STATUS_PENDING_COMPLETION).build();
        Order completed = Order.builder().orderCode("SNI-REF-2").userId(20L).status(OrderStatus.COMPLETED)
                .subtotal(new BigDecimal("1200000")).totalAmount(new BigDecimal("1225000")).build();

        when(referralRepository.findByOrderCodeAndStatus("SNI-REF-2", LookbookReferral.STATUS_PENDING_COMPLETION))
                .thenReturn(List.of(pending));
        when(lookbookRepository.findById(5L)).thenReturn(Optional.of(lookbook));

        service.settleForCompletedOrder(completed);

        assertThat(pending.getStatus()).isEqualTo(LookbookReferral.STATUS_REWARDED);
        assertThat(pending.getRewardCreditAmount()).isEqualByComparingTo("100000");
        verify(loyaltyApi).creditStoreCredit(eq(10L), eq(new BigDecimal("100000")), eq("REFERRAL_REWARD"), eq("asa-look:SNI-REF-2"), eq(null), any());
    }

    @Test
    void settleForCompletedOrder_marksIneligibleWhenSubtotalBelow1M() {
        LookbookReferral pending = LookbookReferral.builder()
                .lookbookId(5L).shareSlug("asa-look").orderCode("SNI-REF-3").buyerUserId(20L)
                .status(LookbookReferral.STATUS_PENDING_COMPLETION).build();
        Order completed = Order.builder().orderCode("SNI-REF-3").userId(20L).status(OrderStatus.COMPLETED)
                .subtotal(new BigDecimal("680000")).totalAmount(new BigDecimal("705000")).build();

        when(referralRepository.findByOrderCodeAndStatus("SNI-REF-3", LookbookReferral.STATUS_PENDING_COMPLETION))
                .thenReturn(List.of(pending));

        service.settleForCompletedOrder(completed);

        assertThat(pending.getStatus()).isEqualTo(LookbookReferral.STATUS_INELIGIBLE_SUBTOTAL);
        verify(loyaltyApi, never()).creditStoreCredit(any(), any(), any(), any(), any(), any());
    }
}
