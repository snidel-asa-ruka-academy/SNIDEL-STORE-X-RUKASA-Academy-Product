package com.snidel.store.loyalty.service;

import com.snidel.store.audit.service.AuditLogService;
import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.identity.domain.UserRole;
import com.snidel.store.loyalty.dto.response.LoyaltyOverviewResponse;
import com.snidel.store.loyalty.entity.LoyaltyAccount;
import com.snidel.store.loyalty.repository.LoyaltyAccountRepository;
import com.snidel.store.loyalty.repository.LoyaltyTierConfigRepository;
import com.snidel.store.loyalty.repository.LoyaltyTransactionRepository;
import com.snidel.store.loyalty.repository.StoreCreditTransactionRepository;
import com.snidel.store.notification.channel.NotificationChannelFactory;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.ConflictException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LoyaltyServiceTest {

    @Mock private LoyaltyAccountRepository accountRepository;
    @Mock private LoyaltyTierConfigRepository tierConfigRepository;
    @Mock private LoyaltyTransactionRepository loyaltyTxRepository;
    @Mock private StoreCreditTransactionRepository creditTxRepository;
    @Mock private IdentityApi identityApi;
    @Mock private NotificationChannelFactory notificationChannelFactory;
    @Mock private AuditLogService auditLogService;

    private LoyaltyService service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-25T10:00:00Z"), ZoneOffset.UTC);
        service = new LoyaltyService(
                accountRepository, tierConfigRepository, loyaltyTxRepository, creditTxRepository,
                identityApi, notificationChannelFactory, auditLogService, clock
        );
    }

    @Test
    void awardPoints_whenTotalIsZeroDueToStoreCredit_clampsEffectiveSpendToZero() {
        LoyaltyAccount account = LoyaltyAccount.builder()
                .userId(1L).tier("SILVER").lifetimeSpend(new BigDecimal("500000"))
                .pointsBalance(10).storeCreditBalance(BigDecimal.ZERO).build();
        when(tierConfigRepository.findAllByOrderByDisplayOrderAsc()).thenReturn(List.of());
        when(loyaltyTxRepository.existsByUserIdAndTxTypeAndReferenceCode(1L, "ORDER_EARN", "SNI-01")).thenReturn(false);
        when(accountRepository.findByUserIdForUpdate(1L)).thenReturn(Optional.of(account));

        int earned = service.awardPointsForCompletedOrder(1L, "SNI-01", BigDecimal.ZERO, new BigDecimal("25000"));

        assertThat(earned).isZero();
        assertThat(account.getLifetimeSpend()).isEqualByComparingTo("500000");
        assertThat(account.getPointsBalance()).isEqualTo(10);
    }

    @Test
    void awardPoints_upgradesSilverToGoldAndMultipliesPoints() {
        LoyaltyAccount account = LoyaltyAccount.builder()
                .userId(2L).tier("SILVER").lifetimeSpend(new BigDecimal("9500000"))
                .pointsBalance(100).storeCreditBalance(BigDecimal.ZERO).build();
        when(tierConfigRepository.findAllByOrderByDisplayOrderAsc()).thenReturn(List.of());
        when(loyaltyTxRepository.existsByUserIdAndTxTypeAndReferenceCode(2L, "ORDER_EARN", "SNI-02")).thenReturn(false);
        when(accountRepository.findByUserIdForUpdate(2L)).thenReturn(Optional.of(account));

        int earned = service.awardPointsForCompletedOrder(2L, "SNI-02", new BigDecimal("1025000"), new BigDecimal("25000"));

        assertThat(earned).isEqualTo(100);
        assertThat(account.getTier()).isEqualTo("GOLD");
        assertThat(account.getLifetimeSpend()).isEqualByComparingTo("10500000");
        assertThat(account.getPointsBalance()).isEqualTo(200);
        verify(notificationChannelFactory).dispatchAll(eq(2L), eq(null), any(), any(), any(), eq("GOLD"));
    }

    @Test
    void redeemPoints_converts100PointsTo50kStoreCredit() {
        AuthenticatedUser user = new AuthenticatedUser(3L, "uid-3", "a@snidel.vn", "User", "CUSTOMER", true);
        LoyaltyAccount account = LoyaltyAccount.builder()
                .userId(3L).tier("SILVER").lifetimeSpend(BigDecimal.ZERO)
                .pointsBalance(250).storeCreditBalance(new BigDecimal("10000")).build();
        when(identityApi.requireActiveUser("uid-3")).thenReturn(user);
        when(accountRepository.findByUserIdForUpdate(3L)).thenReturn(Optional.of(account));
        when(accountRepository.findById(3L)).thenReturn(Optional.of(account));
        when(tierConfigRepository.findAllByOrderByDisplayOrderAsc()).thenReturn(List.of());

        LoyaltyOverviewResponse res = service.redeemPoints("uid-3", 200);

        assertThat(res.pointsBalance()).isEqualTo(50);
        assertThat(res.storeCreditBalance()).isEqualByComparingTo("110000");
    }

    @Test
    void redeemPoints_rejectsNonMultipleOf100() {
        AuthenticatedUser user = new AuthenticatedUser(3L, "uid-3", "a@snidel.vn", "User", "CUSTOMER", true);
        when(identityApi.requireActiveUser("uid-3")).thenReturn(user);

        assertThatThrownBy(() -> service.redeemPoints("uid-3", 150))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void adminAdjustStoreCredit_blocksNegativeBalanceAndLogsAuditOnSuccess() {
        AuthenticatedUser admin = new AuthenticatedUser(99L, "admin-uid", "admin@snidel.vn", "Admin", "ADMIN", true);
        LoyaltyAccount account = LoyaltyAccount.builder()
                .userId(4L).tier("SILVER").lifetimeSpend(BigDecimal.ZERO)
                .pointsBalance(0).storeCreditBalance(new BigDecimal("50000")).build();
        when(identityApi.requireActiveUser("admin-uid")).thenReturn(admin);
        when(accountRepository.findByUserIdForUpdate(4L)).thenReturn(Optional.of(account));
        when(accountRepository.findById(4L)).thenReturn(Optional.of(account));
        when(tierConfigRepository.findAllByOrderByDisplayOrderAsc()).thenReturn(List.of());

        assertThatThrownBy(() -> service.adminAdjustStoreCredit("admin-uid", 4L, new BigDecimal("-60000"), "Thu hồi"))
                .isInstanceOf(ConflictException.class);
        verify(auditLogService, never()).record(any(), any(), any(), any(), any(), any());

        LoyaltyOverviewResponse ok = service.adminAdjustStoreCredit("admin-uid", 4L, new BigDecimal("100000"), "Bù lỗi giao hàng");
        assertThat(ok.storeCreditBalance()).isEqualByComparingTo("150000");
        verify(auditLogService).record(eq("admin-uid"), eq("STORE_CREDIT_ADJUST"), eq("LOYALTY_ACCOUNT"), eq("4"), any(), any());
    }
}
