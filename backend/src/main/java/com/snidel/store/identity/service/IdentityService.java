package com.snidel.store.identity.service;

import com.snidel.store.identity.api.AddressSnapshot;
import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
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
import com.snidel.store.shared.dto.PageResponse;
import com.snidel.store.shared.event.UserSyncedEvent;
import com.snidel.store.shared.exception.AccountLockedException;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.ConflictException;
import com.snidel.store.shared.exception.ForbiddenException;
import com.snidel.store.shared.exception.NotFoundException;
import com.snidel.store.shared.exception.UnauthorizedException;
import com.snidel.store.shared.security.UserAuthSnapshot;
import com.snidel.store.shared.security.UserAuthorityProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class IdentityService implements IdentityApi, UserAuthorityProvider {

    private static final String STAFF_JWT_ISSUER = "snidel-staff-auth";

    private final UserRepository userRepository;
    private final UserAddressRepository addressRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final PasswordEncoder passwordEncoder;
    private final JwtEncoder staffJwtEncoder;
    private final StaffJwtProperties staffJwtProperties;
    private final Clock clock;

    @Transactional
    public UserProfileResponse syncUser(Jwt jwt, AuthSyncRequest request) {
        String firebaseUid = normalizeBlank(jwt.getSubject());
        if (firebaseUid == null) {
            throw new UnauthorizedException("Token không chứa định danh người dùng hợp lệ.");
        }

        String rawEmail = normalizeBlank(jwt.getClaimAsString("email"));
        if (rawEmail == null) {
            throw new BadRequestException("EMAIL_REQUIRED", "Tài khoản Firebase cần có địa chỉ email hợp lệ.", "email");
        }
        String normalizedEmail = rawEmail.toLowerCase(Locale.ROOT);
        boolean emailVerified = Boolean.TRUE.equals(jwt.getClaim("email_verified"));
        String jwtName = normalizeBlank(jwt.getClaimAsString("name"));
        String jwtAvatar = normalizeBlank(jwt.getClaimAsString("picture"));

        User user = userRepository.findByFirebaseUid(firebaseUid)
                .map(existing -> updateSyncedUser(existing, normalizedEmail, emailVerified, jwtAvatar, request))
                .orElseGet(() -> createSyncedUser(firebaseUid, normalizedEmail, emailVerified, jwtName, jwtAvatar, request));

        eventPublisher.publishEvent(new UserSyncedEvent(user.getId(), user.getEmail(), emailVerified));
        return UserProfileResponse.from(user);
    }

    @Transactional(readOnly = true)
    public UserProfileResponse getMyProfile(String firebaseUid) {
        User user = loadActiveUser(firebaseUid);
        return UserProfileResponse.from(user);
    }

    @Transactional
    public UserProfileResponse updateMyProfile(String firebaseUid, UpdateProfileRequest request) {
        User user = loadActiveUser(firebaseUid);
        user.setFullName(request.fullName().trim());
        user.setPhone(normalizeBlank(request.phone()));
        return UserProfileResponse.from(userRepository.save(user));
    }

    @Transactional(readOnly = true)
    public List<AddressResponse> listMyAddresses(String firebaseUid) {
        User user = loadActiveUser(firebaseUid);
        return addressRepository.findByUserIdOrderByIsDefaultDescIdDesc(user.getId())
                .stream()
                .map(AddressResponse::from)
                .toList();
    }

    @Transactional
    public AddressResponse createMyAddress(String firebaseUid, UpsertAddressRequest request) {
        User user = loadActiveUser(firebaseUid);
        boolean makeDefault = Boolean.TRUE.equals(request.isDefault())
                || addressRepository.countByUserId(user.getId()) == 0;
        if (makeDefault) {
            addressRepository.clearDefaultForUser(user.getId());
        }

        UserAddress address = UserAddress.builder()
                .userId(user.getId())
                .recipientName(request.recipientName().trim())
                .phone(request.phone().trim())
                .province(request.province().trim())
                .district(normalizeBlank(request.district()))
                .ward(request.ward().trim())
                .streetLine(request.streetLine().trim())
                .isDefault(makeDefault)
                .build();

        return AddressResponse.from(addressRepository.save(address));
    }

    @Transactional
    public AddressResponse updateMyAddress(String firebaseUid, Long addressId, UpsertAddressRequest request) {
        User user = loadActiveUser(firebaseUid);
        UserAddress address = addressRepository.findByIdAndUserId(addressId, user.getId())
                .orElseThrow(() -> new NotFoundException("ADDRESS_NOT_FOUND", "Không tìm thấy địa chỉ giao hàng."));

        if (Boolean.TRUE.equals(request.isDefault())) {
            addressRepository.clearDefaultForUser(user.getId());
            address.setDefault(true);
        } else if (Boolean.FALSE.equals(request.isDefault())) {
            address.setDefault(false);
        }

        address.setRecipientName(request.recipientName().trim());
        address.setPhone(request.phone().trim());
        address.setProvince(request.province().trim());
        address.setDistrict(normalizeBlank(request.district()));
        address.setWard(request.ward().trim());
        address.setStreetLine(request.streetLine().trim());

        return AddressResponse.from(addressRepository.save(address));
    }

    @Transactional
    public void deleteMyAddress(String firebaseUid, Long addressId) {
        User user = loadActiveUser(firebaseUid);
        UserAddress address = addressRepository.findByIdAndUserId(addressId, user.getId())
                .orElseThrow(() -> new NotFoundException("ADDRESS_NOT_FOUND", "Không tìm thấy địa chỉ giao hàng."));
        addressRepository.delete(address);
    }

    @Override
    @Transactional(readOnly = true)
    public AuthenticatedUser requireActiveUser(String firebaseUid) {
        User user = loadActiveUser(firebaseUid);
        return new AuthenticatedUser(
                user.getId(),
                user.getFirebaseUid(),
                user.getEmail(),
                user.getFullName(),
                user.getRole().name(),
                user.getStatus() == UserStatus.LOCKED
        );
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<AddressSnapshot> findAddressSnapshot(Long userId, Long addressId) {
        return addressRepository.findByIdAndUserId(addressId, userId)
                .map(addr -> new AddressSnapshot(
                        addr.getId(),
                        addr.getRecipientName(),
                        addr.getPhone(),
                        formatAddress(addr)
                ));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UserAuthSnapshot> findByFirebaseUid(String firebaseUid) {
        return userRepository.findByFirebaseUid(firebaseUid)
                .map(user -> new UserAuthSnapshot(
                        user.getId(),
                        user.getRole().name(),
                        user.getStatus() == UserStatus.LOCKED
                ));
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<UserProfileResponse> listUsers(UserRole role, UserStatus status, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 50);
        Page<UserProfileResponse> result = userRepository
                .findAdminUsers(role, status, PageRequest.of(safePage, safeSize))
                .map(UserProfileResponse::from);
        return PageResponse.from(result);
    }

    @Override
    @Transactional
    public UserProfileResponse adminUpdateUser(String actorFirebaseUid, Long targetUserId, UserRole role, UserStatus status) {
        User actor = loadActiveUser(actorFirebaseUid);
        User target = userRepository.findById(targetUserId)
                .orElseThrow(() -> new NotFoundException("USER_NOT_FOUND", "Không tìm thấy người dùng."));

        if (actor.getId().equals(target.getId())) {
            if (status == UserStatus.LOCKED) {
                throw new ConflictException("CANNOT_LOCK_SELF", "Không thể tự khóa tài khoản của chính mình.");
            }
            if (role != null && role != UserRole.ADMIN) {
                throw new ConflictException("CANNOT_DEMOTE_SELF", "Không thể tự hạ quyền ADMIN của chính mình.");
            }
        }
        if (role != null) {
            target.setRole(role);
        }
        if (status != null) {
            target.setStatus(status);
        }
        return UserProfileResponse.from(userRepository.save(target));
    }

    @Override
    @Transactional
    public UserProfileResponse adminCreateUser(
            String actorFirebaseUid,
            String email,
            String fullName,
            String phone,
            String password,
            UserRole role
    ) {
        loadActiveUser(actorFirebaseUid);

        if (role == null || !role.isBackoffice()) {
            throw new BadRequestException(
                    "INVALID_STAFF_ROLE",
                    "Chỉ hỗ trợ tạo tài khoản với vai trò STAFF, CSKH, MERCHANDISER hoặc ADMIN.",
                    "role"
            );
        }

        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        String normalizedFullName = fullName.trim();
        String normalizedPhone = normalizeBlank(phone);

        if (userRepository.findByEmail(normalizedEmail).isPresent()) {
            throw new ConflictException(
                    "EMAIL_CONFLICT",
                    "Email đã được gắn với tài khoản khác.",
                    "email"
            );
        }

        User created = User.builder()
                .firebaseUid("local:" + UUID.randomUUID())
                .email(normalizedEmail)
                .fullName(normalizedFullName)
                .phone(normalizedPhone)
                .passwordHash(passwordEncoder.encode(password))
                .role(role)
                .status(UserStatus.ACTIVE)
                .build();
        return UserProfileResponse.from(userRepository.save(created));
    }

    @Override
    @Transactional(readOnly = true)
    public StaffLoginResponse staffLogin(String email, String password) {
        String normalizedEmail = email == null ? null : email.trim().toLowerCase(Locale.ROOT);
        User user = normalizedEmail == null
                ? null
                : userRepository.findByEmail(normalizedEmail).orElse(null);

        if (user == null
                || user.getPasswordHash() == null
                || password == null
                || !passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new UnauthorizedException(
                    "INVALID_CREDENTIALS",
                    "Email hoặc mật khẩu không chính xác."
            );
        }
        if (user.getRole() == null || !user.getRole().isBackoffice()) {
            throw new ForbiddenException(
                    "STAFF_ONLY",
                    "Chỉ nhân sự nội bộ (STAFF, CSKH, MERCHANDISER hoặc ADMIN) được đăng nhập cổng quản trị."
            );
        }
        if (user.getStatus() == UserStatus.LOCKED) {
            throw new AccountLockedException();
        }

        Instant issuedAt = Instant.now(clock);
        Instant expiresAt = issuedAt.plus(staffJwtProperties.expirationHours(), ChronoUnit.HOURS);
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(STAFF_JWT_ISSUER)
                .subject(user.getFirebaseUid())
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .claim("role", user.getRole().name())
                .build();
        Jwt token = staffJwtEncoder.encode(JwtEncoderParameters.from(header, claims));

        return new StaffLoginResponse(
                token.getTokenValue(),
                expiresAt,
                UserProfileResponse.from(user)
        );
    }

    @Override
    @Transactional
    public void changeStaffPassword(String firebaseUid, String currentPassword, String newPassword) {
        User user = loadActiveUser(firebaseUid);

        if (user.getPasswordHash() == null
                || currentPassword == null
                || !passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new BadRequestException(
                    "INVALID_CURRENT_PASSWORD",
                    "Mật khẩu hiện tại không chính xác.",
                    "currentPassword"
            );
        }
        if (newPassword != null && newPassword.equals(currentPassword)) {
            throw new BadRequestException(
                    "PASSWORD_UNCHANGED",
                    "Mật khẩu mới không được trùng với mật khẩu hiện tại.",
                    "newPassword"
            );
        }

        user.setPasswordHash(passwordEncoder.encode(newPassword));
        userRepository.save(user);
    }

    private User loadActiveUser(String firebaseUid) {
        User user = userRepository.findByFirebaseUid(firebaseUid)
                .orElseThrow(() -> new NotFoundException(
                        "USER_NOT_SYNCED",
                        "Tài khoản chưa được đồng bộ. Vui lòng đăng nhập lại."
                ));
        if (user.getStatus() == UserStatus.LOCKED) {
            throw new AccountLockedException();
        }
        return user;
    }

    private User updateSyncedUser(
            User existing,
            String normalizedEmail,
            boolean emailVerified,
            String jwtAvatar,
            AuthSyncRequest request
    ) {
        if (existing.getStatus() == UserStatus.LOCKED) {
            throw new AccountLockedException();
        }
        // [B1-06] Chỉ áp dụng email mới khi Firebase xác nhận email_verified=true.
        // Email chưa xác thực không được ghi đè email cũ để đóng cửa sổ pre-claim/DoS danh tính.
        if (emailVerified && !existing.getEmail().equals(normalizedEmail)) {
            userRepository.findByEmail(normalizedEmail)
                    .filter(other -> !other.getId().equals(existing.getId()))
                    .ifPresent(other -> {
                        throw new ConflictException(
                                "EMAIL_CONFLICT",
                                "Email đã được gắn với tài khoản khác.",
                                "email"
                        );
                    });
            existing.setEmail(normalizedEmail);
        }
        if (jwtAvatar != null) {
            existing.setAvatarUrl(jwtAvatar);
        }
        if (request != null) {
            String reqName = normalizeBlank(request.fullName());
            if (reqName != null) {
                existing.setFullName(reqName);
            }
            if (request.phone() != null) {
                existing.setPhone(normalizeBlank(request.phone()));
            }
        }
        return userRepository.save(existing);
    }

    private User createSyncedUser(
            String firebaseUid,
            String normalizedEmail,
            boolean emailVerified,
            String jwtName,
            String jwtAvatar,
            AuthSyncRequest request
    ) {
        // [B1-06] users.email là NOT NULL + UNIQUE (V1__init.sql và User.email nullable=false).
        // Vì vậy khi tạo user mới vẫn phải lưu normalizedEmail kể cả khi chưa verified;
        // quyết định giữ behavior cũ ở bước tạo mới này, còn việc cập nhật email của user
        // đã tồn tại phía trên mới bị chặn khi email_verified=false.
        userRepository.findByEmail(normalizedEmail).ifPresent(other -> {
            throw new ConflictException(
                    "EMAIL_CONFLICT",
                    "Email đã được gắn với tài khoản khác.",
                    "email"
            );
        });

        String reqName = request != null ? normalizeBlank(request.fullName()) : null;
        String resolvedName = reqName != null
                ? reqName
                : (jwtName != null ? jwtName : normalizedEmail.substring(0, normalizedEmail.indexOf('@')));
        String reqPhone = request != null ? normalizeBlank(request.phone()) : null;

        User created = User.builder()
                .firebaseUid(firebaseUid)
                .email(normalizedEmail)
                .fullName(resolvedName)
                .phone(reqPhone)
                .avatarUrl(jwtAvatar)
                .role(UserRole.CUSTOMER)
                .status(UserStatus.ACTIVE)
                .build();
        return userRepository.save(created);
    }

    private static String formatAddress(UserAddress addr) {
        List<String> parts = new ArrayList<>();
        parts.add(addr.getStreetLine());
        parts.add(addr.getWard());
        if (addr.getDistrict() != null && !addr.getDistrict().isBlank()) {
            parts.add(addr.getDistrict());
        }
        parts.add(addr.getProvince());
        return String.join(", ", parts);
    }

    private static String normalizeBlank(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
