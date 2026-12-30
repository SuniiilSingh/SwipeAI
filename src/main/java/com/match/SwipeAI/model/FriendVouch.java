package com.match.SwipeAI.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "friend_vouches", indexes = {
    @Index(name = "idx_vouch_target_created", columnList = "target_user_id, approved, created_at DESC")
})
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FriendVouch {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "target_user_id", nullable = false)
    private UUID targetUserId;

    @Column(name = "author_name", length = 50, nullable = false)
    private String authorName;

    @Column(name = "relationship_tag", length = 40, nullable = false)
    private String relationshipTag;

    @Column(name = "vouch_tag", length = 60, nullable = false)
    private String vouchTag;

    @Column(length = 180, nullable = false)
    private String quote;

    @Builder.Default
    @Column(nullable = false)
    private Boolean approved = true;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private OffsetDateTime createdAt;
}
