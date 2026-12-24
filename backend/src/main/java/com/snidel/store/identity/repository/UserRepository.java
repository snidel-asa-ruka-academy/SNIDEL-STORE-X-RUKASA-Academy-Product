package com.snidel.store.identity.repository;

import com.snidel.store.identity.domain.UserRole;
import com.snidel.store.identity.domain.UserStatus;
import com.snidel.store.identity.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByFirebaseUid(String firebaseUid);

    Optional<User> findByEmail(String email);

    @Query("""
            SELECT u FROM User u
            WHERE (:role IS NULL OR u.role = :role)
              AND (:status IS NULL OR u.status = :status)
            ORDER BY u.createdAt DESC
            """)
    Page<User> findAdminUsers(
            @Param("role") UserRole role,
            @Param("status") UserStatus status,
            Pageable pageable
    );

    @Query("""
            SELECT u FROM User u
            WHERE u.role = :role
              AND (:searchPattern IS NULL
                   OR LOWER(u.fullName) LIKE :searchPattern
                   OR LOWER(u.email) LIKE :searchPattern)
            ORDER BY u.createdAt DESC, u.id DESC
            """)
    List<User> findCustomers(
            @Param("role") UserRole role,
            @Param("searchPattern") String searchPattern
    );
}
