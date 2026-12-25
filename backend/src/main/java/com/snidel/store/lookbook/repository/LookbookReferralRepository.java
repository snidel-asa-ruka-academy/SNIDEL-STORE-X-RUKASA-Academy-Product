package com.snidel.store.lookbook.repository;

import com.snidel.store.lookbook.entity.LookbookReferral;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface LookbookReferralRepository extends JpaRepository<LookbookReferral, Long> {

    Optional<LookbookReferral> findByShareSlugAndOrderCode(String shareSlug, String orderCode);

    List<LookbookReferral> findByLookbookIdInOrderByCreatedAtDescIdDesc(Collection<Long> lookbookIds);

    long countByLookbookId(Long lookbookId);
}
