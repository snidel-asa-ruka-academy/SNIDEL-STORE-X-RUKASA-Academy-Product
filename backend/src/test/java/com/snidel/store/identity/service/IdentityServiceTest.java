package com.snidel.store.identity.service;

import com.snidel.store.identity.domain.UserRole;
import com.snidel.store.identity.domain.UserStatus;
import com.snidel.store.identity.dto.request.AuthSyncRequest;
import com.snidel.store.identity.dto.request.UpdateProfileRequest;
import com.snidel.store.identity.dto.request.UpsertAddressRequest;
import com.snidel.store.identity.dto.response.AddressResponse;
import com.snidel.store.identity.dto.response.StaffLoginResponse;
import com.snidel.store.identity.dto.response.UserProfileResponse;
import com.snidel.store.identity.entity.User;
import com.snidel.store.identity.entity.UserAddress;
import com.snidel.store.identity.repository.UserAddressRepository;
import com.snidel.store.identity.repository.UserRepository;
import com.snidel.store.shared.config.StaffJwtProperties;
import com.snidel.store.shared.event.UserSyncedEvent;
import com.snidel.store.shared.exception.AccountLockedException;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.ConflictException;
import com.snidel.store.shared.exception.ForbiddenException;
import com.snidel.store.shared.exception.NotFoundException;
import com.snidel.store.shared.exception.UnauthorizedException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IdentityServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private UserAddressRepository addressRepository;
    @Mock
    private ApplicationEventPublisher eventPublisher;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private JwtEncoder staffJwtEncoder;
    @Mock
    private StaffJwtProperties staffJwtProperties;

    @Spy
    private Clock clock = Clock.fixed(Instant.parse("2026-12-21T00:00:00Z"), ZoneOffset.UTC);

    @InjectMocks
    private IdentityService identityService;

    private Jwt buildJwt(String uid, String email, boolean verified, String name) {
        return Jwt.withTokenValue("mock-token")
                .header("alg", "RS256")
                .subject(uid)
                .claim("email", email)
                .claim("email_verified", verified)
                .claim("name", name)
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();
    }

    private User buildUser(Long id, String uid, String email, UserStatus status) {
        User user = User.builder()
                .firebaseUid(uid)
                .email(email)
                .fullName("Pharita")
                .role(UserRole.CUSTOMER)
                .status(status)
                .build();
        user.setId(id);
        return user;
    }

    @Test
    void syncUser_newUserWithVerifiedEmail_createsCustomerAndPublishesMergeEvent() {
        Jwt jwt = buildJwt("uid-1", " Pharita@Example.COM ", true, "Pharita");
        when(userRepository.findByFirebaseUid("uid-1")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("pharita@example.com")).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User saved = inv.getArgument(0);
            saved.setId(10L);
            return saved;
        });

        UserProfileResponse response = identityService.syncUser(jwt, new AuthSyncRequest(null, "0909123456"));

        assertThat(response.id()).isEqualTo(10L);
        assertThat(response.email()).isEqualTo("pharita@example.com");
        assertThat(response.role()).isEqualTo(UserRole.CUSTOMER);
        assertThat(response.status()).isEqualTo(UserStatus.ACTIVE);

        ArgumentCaptor<UserSyncedEvent> eventCaptor = ArgumentCaptor.forClass(UserSyncedEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        assertThat(eventCaptor.getValue()).isEqualTo(new UserSyncedEvent(10L, "pharita@example.com", true));
    }

    @Test
    void syncUser_existingUserWithUnverifiedEmail_publishesEventWithVerifiedFalse() {
        User existing = buildUser(11L, "uid-2", "asa@example.com", UserStatus.ACTIVE);
        Jwt jwt = buildJwt("uid-2", "asa@example.com", false, "Asa");
        when(userRepository.findByFirebaseUid("uid-2")).thenReturn(Optional.of(existing));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        identityService.syncUser(jwt, null);

        ArgumentCaptor<UserSyncedEvent> eventCaptor = ArgumentCaptor.forClass(UserSyncedEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        assertThat(eventCaptor.getValue().emailVerified()).isFalse();
    }

    @Test
    void syncUser_existingUserWithDifferentUnverifiedEmail_keepsStoredEmail() {
        User existing = buildUser(14L, "uid-2b", "old@example.com", UserStatus.ACTIVE);
        Jwt jwt = buildJwt("uid-2b", "attacker-claim@example.com", false, "Attacker");
        when(userRepository.findByFirebaseUid("uid-2b")).thenReturn(Optional.of(existing));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserProfileResponse response = identityService.syncUser(jwt, null);

        assertThat(response.email()).isEqualTo("old@example.com");
        assertThat(existing.getEmail()).isEqualTo("old@example.com");
        verify(userRepository, never()).findByEmail("attacker-claim@example.com");
    }

    @Test
    void syncUser_lockedUser_throws423AndDoesNotPublishEvent() {
        User locked = buildUser(12L, "uid-locked", "locked@example.com", UserStatus.LOCKED);
        Jwt jwt = buildJwt("uid-locked", "locked@example.com", true, "Locked");
        when(userRepository.findByFirebaseUid("uid-locked")).thenReturn(Optional.of(locked));

        assertThatThrownBy(() -> identityService.syncUser(jwt, null))
                .isInstanceOf(AccountLockedException.class);
        verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    void syncUser_emailBoundToAnotherFirebaseUid_throwsConflict() {
        User other = buildUser(13L, "uid-other", "dup@example.com", UserStatus.ACTIVE);
        Jwt jwt = buildJwt("uid-new", "dup@example.com", true, "New");
        when(userRepository.findByFirebaseUid("uid-new")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("dup@example.com")).thenReturn(Optional.of(other));

        assertThatThrownBy(() -> identityService.syncUser(jwt, null))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void updateMyProfile_blankPhoneNormalizesToNull() {
        User existing = buildUser(15L, "uid-15", "ruka@example.com", UserStatus.ACTIVE);
        existing.setPhone("0901112222");
        when(userRepository.findByFirebaseUid("uid-15")).thenReturn(Optional.of(existing));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserProfileResponse response = identityService.updateMyProfile("uid-15", new UpdateProfileRequest("Ruka", "   "));

        assertThat(response.fullName()).isEqualTo("Ruka");
        assertThat(response.phone()).isNull();
    }

    @Test
    void createMyAddress_withDefaultTrue_clearsPreviousDefaultAndAllowsNullDistrict() {
        User user = buildUser(20L, "uid-20", "member@example.com", UserStatus.ACTIVE);
        when(userRepository.findByFirebaseUid("uid-20")).thenReturn(Optional.of(user));
        when(addressRepository.save(any(UserAddress.class))).thenAnswer(inv -> {
            UserAddress saved = inv.getArgument(0);
            saved.setId(99L);
            return saved;
        });

        AddressResponse created = identityService.createMyAddress("uid-20", new UpsertAddressRequest(
                "Nguyễn Sơn", "0912345678", "TP. Hồ Chí Minh", "  ", "Phường Bến Nghé", "12 Nguyễn Huệ", true
        ));

        verify(addressRepository).clearDefaultForUser(20L);
        assertThat(created.id()).isEqualTo(99L);
        assertThat(created.district()).isNull();
        assertThat(created.isDefault()).isTrue();
    }

    @Test
    void updateOrDeleteAddress_ownedByAnotherUser_throwsNotFound() {
        User user = buildUser(21L, "uid-21", "user21@example.com", UserStatus.ACTIVE);
        when(userRepository.findByFirebaseUid("uid-21")).thenReturn(Optional.of(user));
        when(addressRepository.findByIdAndUserId(777L, 21L)).thenReturn(Optional.empty());

        UpsertAddressRequest req = new UpsertAddressRequest(
                "A", "0912345678", "Hà Nội", null, "Tràng Tiền", "1 Lê Thái Tổ", false
        );
        assertThatThrownBy(() -> identityService.updateMyAddress("uid-21", 777L, req))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> identityService.deleteMyAddress("uid-21", 777L))
                .isInstanceOf(NotFoundException.class);
    }

    private User buildAdmin() {
        User admin = buildUser(1L, "uid-admin", "admin@example.com", UserStatus.ACTIVE);
        admin.setRole(UserRole.ADMIN);
        return admin;
    }

    private User buildStaffUser(Long id, String uid, String email, UserRole role, UserStatus status) {
        User user = buildUser(id, uid, email, status);
        user.setRole(role);
        user.setPasswordHash("$2a$10$stored-hash");
        return user;
    }

    @Test
    void adminCreateUser_staffRole_normalizesAndSavesActiveStaffWithHashedPassword() {
        when(userRepository.findByFirebaseUid("uid-admin")).thenReturn(Optional.of(buildAdmin()));
        when(userRepository.findByEmail("staff@example.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("StaffPass@2026")).thenReturn("$2a$10$encoded-hash");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User saved = inv.getArgument(0);
            saved.setId(50L);
            return saved;
        });

        UserProfileResponse response = identityService.adminCreateUser(
                "uid-admin",
                "  Staff@Example.COM  ",
                "  Nhân Viên Mới  ",
                "   ",
                "StaffPass@2026",
                UserRole.STAFF
        );

        assertThat(response.id()).isEqualTo(50L);
        assertThat(response.firebaseUid()).startsWith("local:");
        assertThat(response.email()).isEqualTo("staff@example.com");
        assertThat(response.fullName()).isEqualTo("Nhân Viên Mới");
        assertThat(response.phone()).isNull();
        assertThat(response.role()).isEqualTo(UserRole.STAFF);
        assertThat(response.status()).isEqualTo(UserStatus.ACTIVE);

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(userCaptor.capture());
        User saved = userCaptor.getValue();
        assertThat(saved.getRole()).isEqualTo(UserRole.STAFF);
        assertThat(saved.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(saved.getPasswordHash()).isEqualTo("$2a$10$encoded-hash");
        assertThat(saved.getFirebaseUid()).startsWith("local:");
    }

    @Test
    void adminCreateUser_customerRole_throwsBadRequest() {
        when(userRepository.findByFirebaseUid("uid-admin")).thenReturn(Optional.of(buildAdmin()));

        assertThatThrownBy(() -> identityService.adminCreateUser(
                "uid-admin",
                "new@example.com",
                "Khách hàng",
                null,
                "Secret123",
                UserRole.CUSTOMER
        ))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("STAFF, CSKH, MERCHANDISER hoặc ADMIN")
                .extracting(ex -> ((BadRequestException) ex).getCode())
                .isEqualTo("INVALID_STAFF_ROLE");
        verify(userRepository, never()).save(any());
    }

    @Test
    void adminCreateUser_duplicateEmail_throwsConflict() {
        User existing = buildUser(23L, "uid-other", "dup@example.com", UserStatus.ACTIVE);
        when(userRepository.findByFirebaseUid("uid-admin")).thenReturn(Optional.of(buildAdmin()));
        when(userRepository.findByEmail("dup@example.com")).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> identityService.adminCreateUser(
                "uid-admin",
                " DUP@example.com ",
                "Nhân viên mới",
                null,
                "Secret123",
                UserRole.STAFF
        ))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Email đã được gắn")
                .extracting(ex -> ((ConflictException) ex).getCode())
                .isEqualTo("EMAIL_CONFLICT");
        verify(userRepository, never()).save(any());
    }

    @Test
    void staffLogin_validAdminCredentials_returnsSignedTokenWithStaffClaims() {
        User admin = buildStaffUser(2L, "local:seed-admin-001", "admin@snidel.vn", UserRole.ADMIN, UserStatus.ACTIVE);
        when(userRepository.findByEmail("admin@snidel.vn")).thenReturn(Optional.of(admin));
        when(passwordEncoder.matches("SnidelAdmin@2026", "$2a$10$stored-hash")).thenReturn(true);
        when(staffJwtProperties.expirationHours()).thenReturn(12L);
        when(staffJwtEncoder.encode(any())).thenReturn(Jwt.withTokenValue("signed-staff-token")
                .header("alg", "HS256")
                .subject("local:seed-admin-001")
                .claim("role", "ADMIN")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(43200))
                .build());

        StaffLoginResponse response = identityService.staffLogin(" Admin@Snidel.VN ", "SnidelAdmin@2026");

        assertThat(response.accessToken()).isEqualTo("signed-staff-token");
        assertThat(response.expiresAt()).isEqualTo(Instant.parse("2026-12-21T00:00:00Z").plus(12, ChronoUnit.HOURS));
        assertThat(response.user().id()).isEqualTo(2L);
        assertThat(response.user().email()).isEqualTo("admin@snidel.vn");
        assertThat(response.user().role()).isEqualTo(UserRole.ADMIN);

        ArgumentCaptor<JwtEncoderParameters> paramsCaptor = ArgumentCaptor.forClass(JwtEncoderParameters.class);
        verify(staffJwtEncoder).encode(paramsCaptor.capture());
        JwtClaimsSet claims = paramsCaptor.getValue().getClaims();
        assertThat(claims.getClaimAsString("iss")).isEqualTo("snidel-staff-auth");
        assertThat(claims.getSubject()).isEqualTo("local:seed-admin-001");
        assertThat((Object) claims.getClaim("role")).isEqualTo("ADMIN");
        assertThat(paramsCaptor.getValue().getJwsHeader().getAlgorithm().getName()).isEqualTo("HS256");
    }

    @Test
    void staffLogin_wrongPassword_throwsUnauthorized() {
        User admin = buildStaffUser(2L, "local:seed-admin-001", "admin@snidel.vn", UserRole.ADMIN, UserStatus.ACTIVE);
        when(userRepository.findByEmail("admin@snidel.vn")).thenReturn(Optional.of(admin));
        when(passwordEncoder.matches("WrongPassword", "$2a$10$stored-hash")).thenReturn(false);

        assertThatThrownBy(() -> identityService.staffLogin("admin@snidel.vn", "WrongPassword"))
                .isInstanceOf(UnauthorizedException.class)
                .extracting(ex -> ((UnauthorizedException) ex).getCode())
                .isEqualTo("INVALID_CREDENTIALS");
        verify(staffJwtEncoder, never()).encode(any());
    }

    @Test
    void staffLogin_customerRole_throwsForbiddenStaffOnly() {
        User customer = buildStaffUser(3L, "uid-customer", "customer@example.com", UserRole.CUSTOMER, UserStatus.ACTIVE);
        when(userRepository.findByEmail("customer@example.com")).thenReturn(Optional.of(customer));
        when(passwordEncoder.matches("Customer@2026", "$2a$10$stored-hash")).thenReturn(true);

        assertThatThrownBy(() -> identityService.staffLogin("customer@example.com", "Customer@2026"))
                .isInstanceOf(ForbiddenException.class)
                .extracting(ex -> ((ForbiddenException) ex).getCode())
                .isEqualTo("STAFF_ONLY");
        verify(staffJwtEncoder, never()).encode(any());
    }

    @Test
    void staffLogin_lockedUser_throwsAccountLocked() {
        User locked = buildStaffUser(4L, "local:seed-staff-001", "staff@snidel.vn", UserRole.STAFF, UserStatus.LOCKED);
        when(userRepository.findByEmail("staff@snidel.vn")).thenReturn(Optional.of(locked));
        when(passwordEncoder.matches("SnidelStaff@2026", "$2a$10$stored-hash")).thenReturn(true);

        assertThatThrownBy(() -> identityService.staffLogin("staff@snidel.vn", "SnidelStaff@2026"))
                .isInstanceOf(AccountLockedException.class);
        verify(staffJwtEncoder, never()).encode(any());
    }

    @Test
    void changeStaffPassword_correctCurrent_savesNewHash() {
        User staff = buildStaffUser(5L, "local:seed-staff-001", "staff@snidel.vn", UserRole.STAFF, UserStatus.ACTIVE);
        when(userRepository.findByFirebaseUid("local:seed-staff-001")).thenReturn(Optional.of(staff));
        when(passwordEncoder.matches("OldPass@2026", "$2a$10$stored-hash")).thenReturn(true);
        when(passwordEncoder.encode("NewPass@2026")).thenReturn("$2a$10$new-hash");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        identityService.changeStaffPassword("local:seed-staff-001", "OldPass@2026", "NewPass@2026");

        assertThat(staff.getPasswordHash()).isEqualTo("$2a$10$new-hash");
        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(userCaptor.capture());
        assertThat(userCaptor.getValue().getPasswordHash()).isEqualTo("$2a$10$new-hash");
    }

    @Test
    void changeStaffPassword_wrongCurrent_throwsInvalidCurrentPassword() {
        User staff = buildStaffUser(5L, "local:seed-staff-001", "staff@snidel.vn", UserRole.STAFF, UserStatus.ACTIVE);
        when(userRepository.findByFirebaseUid("local:seed-staff-001")).thenReturn(Optional.of(staff));
        when(passwordEncoder.matches("WrongPass", "$2a$10$stored-hash")).thenReturn(false);

        assertThatThrownBy(() -> identityService.changeStaffPassword("local:seed-staff-001", "WrongPass", "NewPass@2026"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("không chính xác")
                .extracting(ex -> ((BadRequestException) ex).getCode())
                .isEqualTo("INVALID_CURRENT_PASSWORD");
        verify(userRepository, never()).save(any());
    }

    @Test
    void changeStaffPassword_sameAsCurrent_throwsPasswordUnchanged() {
        User staff = buildStaffUser(5L, "local:seed-staff-001", "staff@snidel.vn", UserRole.STAFF, UserStatus.ACTIVE);
        when(userRepository.findByFirebaseUid("local:seed-staff-001")).thenReturn(Optional.of(staff));
        when(passwordEncoder.matches("OldPass@2026", "$2a$10$stored-hash")).thenReturn(true);

        assertThatThrownBy(() -> identityService.changeStaffPassword("local:seed-staff-001", "OldPass@2026", "OldPass@2026"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("trùng")
                .extracting(ex -> ((BadRequestException) ex).getCode())
                .isEqualTo("PASSWORD_UNCHANGED");
        verify(userRepository, never()).save(any());
    }

    @Test
    void changeStaffPassword_noStoredHash_throwsInvalidCurrentPassword() {
        User firebaseOnly = buildUser(6L, "uid-firebase", "firebase@example.com", UserStatus.ACTIVE);
        when(userRepository.findByFirebaseUid("uid-firebase")).thenReturn(Optional.of(firebaseOnly));

        assertThatThrownBy(() -> identityService.changeStaffPassword("uid-firebase", "anything", "NewPass@2026"))
                .isInstanceOf(BadRequestException.class)
                .extracting(ex -> ((BadRequestException) ex).getCode())
                .isEqualTo("INVALID_CURRENT_PASSWORD");
        verify(userRepository, never()).save(any());
    }
}
