package com.match.SwipeAI.repository;

import com.match.SwipeAI.model.FriendVouch;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface FriendVouchRepository extends JpaRepository<FriendVouch, UUID> {
    List<FriendVouch> findTop5ByTargetUserIdAndApprovedTrueOrderByCreatedAtDesc(UUID targetUserId);
    List<FriendVouch> findByTargetUserIdOrderByCreatedAtDesc(UUID targetUserId);
    long countByTargetUserId(UUID targetUserId);
}
