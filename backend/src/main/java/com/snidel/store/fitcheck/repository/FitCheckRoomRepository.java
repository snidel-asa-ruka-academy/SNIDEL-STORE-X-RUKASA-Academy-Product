package com.snidel.store.fitcheck.repository;

import com.snidel.store.fitcheck.entity.FitCheckRoom;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface FitCheckRoomRepository extends JpaRepository<FitCheckRoom, Long> {

    Optional<FitCheckRoom> findByRoomCode(String roomCode);

    boolean existsByRoomCode(String roomCode);

    List<FitCheckRoom> findTop100ByOrderByCreatedAtDescIdDesc();
}
