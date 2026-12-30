package com.match.SwipeAI.repository;

import com.match.SwipeAI.model.VirtualChaiCall;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface VirtualChaiCallRepository extends JpaRepository<VirtualChaiCall, UUID> {
    Optional<VirtualChaiCall> findTopByMatchIdOrderByCreatedAtDesc(UUID matchId);
}
