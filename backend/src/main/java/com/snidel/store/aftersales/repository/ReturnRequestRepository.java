package com.snidel.store.aftersales.repository;

import com.snidel.store.aftersales.domain.ReturnRequestStatus;
import com.snidel.store.aftersales.entity.ReturnRequest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ReturnRequestRepository extends JpaRepository<ReturnRequest, Long> {

    List<ReturnRequest> findByOrderIdOrderByCreatedAtDescIdDesc(Long orderId);

    List<ReturnRequest> findAllByOrderByCreatedAtDescIdDesc();

    List<ReturnRequest> findByStatusOrderByCreatedAtDescIdDesc(ReturnRequestStatus status);
}
