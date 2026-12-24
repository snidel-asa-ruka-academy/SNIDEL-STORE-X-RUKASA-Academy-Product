package com.snidel.store.closet.repository;

import com.snidel.store.closet.entity.ClosetItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ClosetItemRepository extends JpaRepository<ClosetItem, Long> {

    List<ClosetItem> findByUserIdOrderByCreatedAtDescIdDesc(Long userId);

    Optional<ClosetItem> findByIdAndUserId(Long id, Long userId);
}
