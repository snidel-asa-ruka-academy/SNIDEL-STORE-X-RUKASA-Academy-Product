package com.snidel.store.fitcheck.repository;

import com.snidel.store.fitcheck.entity.FitCheckVote;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface FitCheckVoteRepository extends JpaRepository<FitCheckVote, Long> {

    long countByRoomIdAndProductSlugIn(Long roomId, Collection<String> productSlugs);

    @Query("""
            SELECT v.productSlug, COUNT(v.id)
            FROM FitCheckVote v
            WHERE v.roomId = :roomId
            GROUP BY v.productSlug
            """)
    List<Object[]> countGroupedByProductSlug(@Param("roomId") Long roomId);

    List<FitCheckVote> findByRoomIdOrderByCreatedAtDescIdDesc(Long roomId, Pageable pageable);

    @Query("""
            SELECT v.roomId, COUNT(v.id)
            FROM FitCheckVote v
            WHERE v.roomId IN :roomIds
            GROUP BY v.roomId
            """)
    List<Object[]> countGroupedByRoomId(@Param("roomIds") Collection<Long> roomIds);
}
