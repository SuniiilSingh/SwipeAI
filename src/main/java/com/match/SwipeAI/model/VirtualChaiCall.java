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
@Table(name = "virtual_chai_calls", indexes = {
    @Index(name = "idx_vchai_match_status", columnList = "match_id, status, created_at DESC"),
    @Index(name = "idx_vchai_caller", columnList = "caller_id, created_at DESC")
})
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VirtualChaiCall {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "match_id", nullable = false)
    private UUID matchId;

    @Column(name = "caller_id", nullable = false)
    private UUID callerId;

    @Column(name = "recipient_id")
    private UUID recipientId;

    @Column(name = "room_name", length = 80, nullable = false)
    private String roomName;

    @Builder.Default
    @Column(name = "is_video", nullable = false)
    private Boolean isVideo = false;

    @Builder.Default
    @Column(length = 24, nullable = false)
    private String status = "RINGING"; // RINGING, CONNECTED, DECLINED, ENDED

    @Builder.Default
    @Column(name = "credit_deducted", nullable = false)
    private Boolean creditDeducted = false;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "connected_at")
    private OffsetDateTime connectedAt;

    @Column(name = "ended_at")
    private OffsetDateTime endedAt;
}
