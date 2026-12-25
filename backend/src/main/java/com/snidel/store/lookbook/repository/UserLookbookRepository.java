package com.snidel.store.lookbook.repository;

import com.snidel.store.lookbook.entity.UserLookbook;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface UserLookbookRepository extends JpaRepository<UserLookbook, Long> {

    Optional<UserLookbook> findByShareSlug(String shareSlug);

    boolean existsByShareSlug(String shareSlug);

    List<UserLookbook> findByUserIdOrderByCreatedAtDescIdDesc(Long userId);

    List<UserLookbook> findAllByOrderByCreatedAtDescIdDesc();

    Optional<UserLookbook> findByIdAndUserId(Long id, Long userId);

    @Modifying(flushAutomatically = true)
    @Query("UPDATE UserLookbook l SET l.viewCount = l.viewCount + 1 WHERE l.id = :id")
    int incrementViewCount(@Param("id") Long id);
}
