package com.match.SwipeAI.model;

import com.match.SwipeAI.enums.DatingIntent;
import com.match.SwipeAI.enums.Gender;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Core User Entity.
 * Represents registered account, verification status (DigiLocker ZK & WhatsApp),
 * dynamic anti-ghosting Karma rating (0-200), and spatial coordinates for Uber H3 clustering.
 */
@Entity
@Table(name = "users", indexes = {
    @Index(name = "idx_users_discovery", columnList = "gender, intent, birth_date"),
    @Index(name = "idx_users_lat_lng", columnList = "latitude, longitude"),
    @Index(name = "idx_users_active_gender_age", columnList = "is_incognito, gender, birth_date"),
    @Index(name = "idx_users_karma", columnList = "karma_score DESC")
})
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "phone_e164", unique = true, length = 20)
    private String phoneE164;

    @Builder.Default
    @Column(name = "whatsapp_verified")
    private Boolean whatsappVerified = false;

    @Builder.Default
    @Column(name = "digilocker_verified")
    private Boolean digilockerVerified = false;

    /**
     * SHA-256 hash of DigiLocker subject ID to prevent multiple account creations
     * without storing raw Aadhaar numbers.
     */
    @Column(name = "digilocker_sub_hash", unique = true, length = 64)
    private String digilockerSubHash;

    /**
     * 3D Biometric Liveness score (0.00 - 1.00). >= 0.85 indicates verified live human.
     */
    @Builder.Default
    @Column(name = "liveness_score")
    private Double livenessScore = 0.0;

    /**
     * Biometric 1:1 Face Match verified against profile photos.
     */
    @Builder.Default
    @Column(name = "face_verified")
    private Boolean faceVerified = false;

    /**
     * Flag indicating user needs to retake 3D liveness selfie due to poor lighting or blur.
     * Drives all 4 recovery surfaces (Discovery, Matches, Profile, Notification).
     */
    @Builder.Default
    @Column(name = "needs_liveness_retry")
    private Boolean needsLivenessRetry = false;

    @Builder.Default
    @Column(name = "liveness_status", length = 30)
    private String livenessStatus = "PENDING";

    /**
     * Dynamic Ghost-Buster Karma score (0 - 200, default 100).
     * High karma grants profile spotlighting; ghosters get deprioritized.
     */
    @Builder.Default
    @Column(name = "karma_score")
    private Integer karmaScore = 100;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private Gender gender;

    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private DatingIntent intent;

    @Column(name = "birth_date")
    private LocalDate birthDate;

    @Builder.Default
    @Column(name = "is_incognito")
    private Boolean isIncognito = false;

    @Builder.Default
    @Column(name = "is_discreet_mode")
    private Boolean isDiscreetMode = false;

    @Column(name = "latitude")
    private Double latitude;

    @Column(name = "longitude")
    private Double longitude;

    @Column(name = "h3_index_res8")
    private Long h3IndexRes8;

    @Builder.Default
    @Column(name = "sparks_balance")
    private Integer sparksBalance = 3;

    @Builder.Default
    @Column(name = "boosts_balance")
    private Integer boostsBalance = 0;

    @Builder.Default
    @Column(name = "direct_dms_balance")
    private Integer directDmsBalance = 0;

    @Builder.Default
    @Column(name = "has_active_pass")
    private Boolean hasActivePass = false;

    @Column(name = "pass_expiry")
    private OffsetDateTime passExpiry;

    @Column(name = "email", length = 150)
    private String email;

    @Builder.Default
    @Column(name = "email_verified")
    private Boolean emailVerified = false;

    @Builder.Default
    @Column(name = "auth_provider", length = 30)
    private String authProvider = "PHONE";

    @Builder.Default
    @Column(name = "marketing_opt_in")
    private Boolean marketingOptIn = false;

    @Column(name = "marketing_opt_in_at")
    private OffsetDateTime marketingOptInAt;

    @Column(name = "boost_expiry")
    private OffsetDateTime boostExpiry;

    @Builder.Default
    @Column(name = "rewinds_balance")
    private Integer rewindsBalance = 1;

    @Builder.Default
    @Column(name = "like_peeks_balance")
    private Integer likePeeksBalance = 0;

    @Column(name = "referral_code", unique = true, length = 16)
    private String referralCode;

    @Column(name = "referred_by_user_id")
    private UUID referredByUserId;

    @Builder.Default
    @Column(name = "referral_reward_claimed")
    private Boolean referralRewardClaimed = false;

    @Builder.Default
    @Column(name = "verified_referral_count")
    private Integer verifiedReferralCount = 0;

    @Column(name = "last_reengagement_push_at")
    private OffsetDateTime lastReengagementPushAt;

    @Builder.Default
    @Column(name = "audio_call_credits")
    private Integer audioCallCredits = 0;

    @Builder.Default
    @Column(name = "video_call_credits")
    private Integer videoCallCredits = 0;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private OffsetDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;
}
