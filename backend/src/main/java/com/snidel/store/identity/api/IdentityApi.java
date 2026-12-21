package com.snidel.store.identity.api;

import com.snidel.store.identity.domain.UserRole;
import com.snidel.store.identity.domain.UserStatus;
import com.snidel.store.identity.dto.response.StaffLoginResponse;
import com.snidel.store.identity.dto.response.UserProfileResponse;
import com.snidel.store.shared.dto.PageResponse;

import java.util.Optional;

public interface IdentityApi {

    AuthenticatedUser requireActiveUser(String firebaseUid);

    Optional<AddressSnapshot> findAddressSnapshot(Long userId, Long addressId);

    PageResponse<UserProfileResponse> listUsers(UserRole role, UserStatus status, int page, int size);

    UserProfileResponse adminUpdateUser(String actorFirebaseUid, Long targetUserId, UserRole role, UserStatus status);

    UserProfileResponse adminCreateUser(
            String actorFirebaseUid,
            String email,
            String fullName,
            String phone,
            String password,
            UserRole role
    );

    StaffLoginResponse staffLogin(String email, String password);

    void changeStaffPassword(String firebaseUid, String currentPassword, String newPassword);
}
