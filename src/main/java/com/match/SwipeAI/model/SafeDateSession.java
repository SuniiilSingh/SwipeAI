package com.match.SwipeAI.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Persistent SafeDate Check-In & SOS Timer session.
 */
@Entity
@Table(name = "safe_date_sessions", indexes = {
        @Index(name = "idx_safedate_token", columnList = "tracking_session_id", unique = true),
        @Index(name = "idx_safedate_user_status", columnList = "user_id, status")
})
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SafeDateSession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tracking_session_id", nullable = false, unique = true, length = 40)
    private String trackingSessionId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "safe_spot_id", nullable = false)
    private Long safeSpotId;

    @Column(name = "cafe_name", length = 120)
    private String cafeName;

    @Column(name = "cafe_address", length = 255)
    private String cafeAddress;

    @Column(name = "discount_coupon", length = 40)
    private String discountCoupon;

    @Column(name = "guardian_phone", length = 32)
    private String guardianPhone;

    @Column(name = "guardian_name", length = 80)
    private String guardianName;

    @Builder.Default
    @Column(nullable = false, length = 24)
    private String status = "ACTIVE"; // ACTIVE, SAFE, SOS_TRIGGERED

    @Builder.Default
    @Column(name = "duration_minutes")
    private Integer durationMinutes = 60;

    @Column(name = "expires_at")
    private OffsetDateTime expiresAt;

    @Column(name = "checked_in_at")
    private OffsetDateTime checkedInAt;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private OffsetDateTime createdAt;
}
