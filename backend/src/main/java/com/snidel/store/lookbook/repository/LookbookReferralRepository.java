package com.snidel.store.lookbook.repository;

import com.snidel.store.lookbook.entity.LookbookReferral;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface LookbookReferralRepository extends JpaRepository<LookbookReferral, Long> {

    Optional<LookbookReferral> findByShareSlugAndOrderCode(String shareSlug, String orderCode);

    List<LookbookReferral> findByOrderCodeAndStatus(String orderCode, String status);

    List<LookbookReferral> findByLookbookIdInOrderByCreatedAtDescIdDesc(Collection<Long> lookbookIds);

    long countByLookbookId(Long lookbookId);

    @Query("""
            SELECT r.lookbookId, COUNT(r)
            FROM LookbookReferral r
            WHERE r.lookbookId IN :lookbookIds
            GROUP BY r.lookbookId
            """)
    List<Object[]> countGroupedByLookbookIdIn(@Param("lookbookIds") Collection<Long> lookbookIds);
}
