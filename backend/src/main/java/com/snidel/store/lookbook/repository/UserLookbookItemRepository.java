package com.snidel.store.lookbook.repository;

import com.snidel.store.lookbook.entity.UserLookbookItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface UserLookbookItemRepository extends JpaRepository<UserLookbookItem, Long> {

    List<UserLookbookItem> findByLookbookIdOrderByDisplayOrderAscIdAsc(Long lookbookId);

    List<UserLookbookItem> findByLookbookIdInOrderByLookbookIdAscDisplayOrderAscIdAsc(Collection<Long> lookbookIds);

    void deleteByLookbookId(Long lookbookId);

    long countByLookbookId(Long lookbookId);
}
