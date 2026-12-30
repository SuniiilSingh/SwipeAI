package com.match.SwipeAI.repository;

import com.match.SwipeAI.model.SafeDateSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface SafeDateSessionRepository extends JpaRepository<SafeDateSession, Long> {
    Optional<SafeDateSession> findByTrackingSessionId(String trackingSessionId);
    Optional<SafeDateSession> findTopByUserIdAndStatusOrderByCreatedAtDesc(UUID userId, String status);
    List<SafeDateSession> findByStatusAndExpiresAtBefore(String status, OffsetDateTime cutoff);
}
