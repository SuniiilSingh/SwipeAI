package com.match.SwipeAI.repository;

import com.match.SwipeAI.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface UserRepository extends JpaRepository<User, UUID> {
    Optional<User> findByPhoneE164(String phoneE164);
    Optional<User> findByEmailIgnoreCase(String email);
    Optional<User> findByDigilockerSubHash(String digilockerSubHash);
    Optional<User> findByReferralCodeIgnoreCase(String referralCode);
    List<User> findTop100ByLastReengagementPushAtIsNullOrLastReengagementPushAtBefore(OffsetDateTime cutoff);
}
