package com.match.SwipeAI.controller;

import com.match.SwipeAI.dto.ProfileDto;
import com.match.SwipeAI.service.ProfileService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Profile and Cultural Canvas Controller.
 * Manages dietary preferences, living status, vernacular voice prompts,
 * Meme DNA daily swipes, and Cosmic Chemistry 2.0 vibe cards.
 */
@CrossOrigin
@RestController
@RequestMapping("/v1/profiles")
@RequiredArgsConstructor
public class ProfileController {

    private final ProfileService profileService;

    /**
     * Fetch full cultural profile of the authenticated user.
     *
     * @param userId Authenticated user UUID
     * @return Profile response with badges and balances
     */
    @GetMapping("/me")
    public ResponseEntity<ProfileDto.ProfileResponse> getMyProfile(@AuthenticationPrincipal UUID userId) {
        ProfileDto.ProfileResponse response = profileService.getProfile(userId);
        return ResponseEntity.ok(response);
    }

    /**
     * Update cultural context, living situation, diet, or photos.
     *
     * @param userId Authenticated user UUID
     * @param request Updated profile fields
     * @return Updated profile response
     */
    @PutMapping("/me")
    public ResponseEntity<ProfileDto.ProfileResponse> updateMyProfile(
            @AuthenticationPrincipal UUID userId,
            @RequestBody ProfileDto.ProfileRequest request) {
        ProfileDto.ProfileResponse response = profileService.updateProfile(userId, request);
        return ResponseEntity.ok(response);
    }

    /**
     * Update user's device GPS coordinates for real-time proximity and distance calculation.
     *
     * @param userId Authenticated user UUID
     * @param request Latitude and Longitude
     * @return Updated profile with refreshed coordinates
     */
    @PutMapping("/location")
    public ResponseEntity<ProfileDto.ProfileResponse> updateLocation(
            @AuthenticationPrincipal UUID userId,
            @RequestBody ProfileDto.LocationUpdateRequest request) {
        ProfileDto.ProfileResponse response = profileService.updateLocation(
                userId,
                request.getLatitude(),
                request.getLongitude(),
                request.getCity(),
                request.getLocation()
        );
        return ResponseEntity.ok(response);
    }

    /**
     * Upload or update a vernacular Hinglish/regional voice prompt snippet.
     *
     * @param userId Authenticated user UUID
     * @param request Voice prompt URL, duration in seconds, and transcript
     * @return Updated profile
     */
    @PostMapping("/voice-prompt")
    public ResponseEntity<ProfileDto.ProfileResponse> uploadVoicePrompt(
            @AuthenticationPrincipal UUID userId,
            @RequestBody ProfileDto.VoicePromptUploadRequest request) {
        ProfileDto.ProfileResponse response = profileService.updateVoicePrompt(userId, request);
        return ResponseEntity.ok(response);
    }

    /**
     * Record a meme swipe for the 5-meme daily humor calibration mini-game.
     *
     * @param userId Authenticated user UUID
     * @param request Meme ID and like/pass boolean
     * @return Confirmation
     */
    @PostMapping("/meme-dna/swipe")
    public ResponseEntity<Map<String, String>> recordMemeSwipe(
            @AuthenticationPrincipal UUID userId,
            @RequestBody ProfileDto.MemeSwipeRequest request) {
        profileService.recordMemeSwipe(userId, request);
        return ResponseEntity.ok(Map.of("status", "success", "message", "Meme DNA profile updated."));
    }

    @GetMapping("/referral")
    public ResponseEntity<Map<String, Object>> getReferralSummary(@AuthenticationPrincipal UUID userId) {
        return ResponseEntity.ok(profileService.getReferralSummary(userId));
    }

    @PostMapping("/referral/apply")
    public ResponseEntity<Map<String, Object>> applyReferralCode(
            @AuthenticationPrincipal UUID userId,
            @RequestBody Map<String, String> body) {
        Map<String, Object> result = profileService.applyReferralCode(userId, body != null ? body.get("code") : null);
        if (Boolean.FALSE.equals(result.get("success"))) {
            return ResponseEntity.badRequest().body(result);
        }
        return ResponseEntity.ok(result);
    }

    @PostMapping("/domain-badge/send-otp")
    public ResponseEntity<Map<String, Object>> sendDomainBadgeOtp(
            @AuthenticationPrincipal UUID userId,
            @RequestBody Map<String, String> body) {
        String email = body != null ? body.get("email") : null;
        String orgName = body != null ? body.get("orgNameOverride") : null;
        return ResponseEntity.ok(profileService.sendDomainBadgeOtp(userId, email, orgName));
    }

    @PostMapping("/domain-badge/verify")
    public ResponseEntity<Map<String, Object>> verifyDomainBadgeOtp(
            @AuthenticationPrincipal UUID userId,
            @RequestBody Map<String, String> body) {
        String email = body != null ? body.get("email") : null;
        String otp = body != null ? body.get("otp") : null;
        String orgName = body != null ? body.get("orgNameOverride") : null;
        Map<String, Object> result = profileService.verifyDomainBadgeOtp(userId, email, otp, orgName);
        if (Boolean.FALSE.equals(result.get("success"))) {
            return ResponseEntity.badRequest().body(result);
        }
        return ResponseEntity.ok(result);
    }

    @DeleteMapping("/domain-badge")
    public ResponseEntity<Map<String, Object>> clearDomainBadge(@AuthenticationPrincipal UUID userId) {
        profileService.clearDomainBadge(userId);
        return ResponseEntity.ok(Map.of("success", true, "message", "Organization badge unlinked."));
    }

    @GetMapping("/vouches")
    public ResponseEntity<Map<String, Object>> getMyVouches(@AuthenticationPrincipal UUID userId) {
        return ResponseEntity.ok(profileService.getMyVouches(userId));
    }

    @DeleteMapping("/vouches/{vouchId}")
    public ResponseEntity<Map<String, Object>> deleteMyVouch(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID vouchId) {
        boolean deleted = profileService.deleteMyVouch(userId, vouchId);
        return deleted
                ? ResponseEntity.ok(Map.of("success", true))
                : ResponseEntity.status(404).body(Map.of("success", false, "message", "Vouch not found."));
    }

    /**
     * Generate modern Cosmic Chemistry 2.0 astrological synergy report and vibe card.
     *
     * @param userId Authenticated user UUID
     * @param targetUserId Candidate user UUID
     * @return Synastry report and conversational spark
     */
    @GetMapping("/cosmic-chemistry/{targetUserId}")
    public ResponseEntity<ProfileDto.CosmicChemistryResponse> getCosmicChemistry(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID targetUserId) {
        ProfileDto.CosmicChemistryResponse response = profileService.getCosmicChemistry(userId, targetUserId);
        return ResponseEntity.ok(response);
    }

    /**
     * Fetch public profile view by user ID.
     *
     * @param id Target user UUID
     * @return Public profile details
     */
    @GetMapping("/{id}")
    public ResponseEntity<ProfileDto.ProfileResponse> getProfileById(@PathVariable UUID id) {
        ProfileDto.ProfileResponse response = profileService.getProfile(id);
        return ResponseEntity.ok(response);
    }

    /**
     * Delete user account and profile data (Right to Erasure / DPDP compliance).
     *
     * @param userId Authenticated user UUID
     * @return Confirmation
     */
    @DeleteMapping("/me")
    public ResponseEntity<Map<String, String>> deleteMyProfile(
            @AuthenticationPrincipal UUID userId,
            @RequestBody(required = false) Map<String, String> body,
            jakarta.servlet.http.HttpServletRequest request) {
        String reason = (body != null && body.containsKey("reason")) ? body.get("reason") : "IN_APP_SETTINGS";
        String remarks = (body != null && body.containsKey("remarks")) ? body.get("remarks") : null;
        String clientIp = request.getHeader("X-Forwarded-For");
        if (clientIp == null || clientIp.isBlank()) clientIp = request.getRemoteAddr();
        String userAgent = request.getHeader("User-Agent");

        profileService.deleteProfileWithAudit(userId, "IN_APP_SETTINGS", reason, remarks, clientIp, userAgent);
        return ResponseEntity.ok(Map.of("status", "success", "message", "Account and profile deleted successfully."));
    }

    /**
     * Report an objectionable profile or abusive candidate.
     * Complies with Apple Guideline 1.2 & Google Play UGC Policies.
     */
    @PostMapping("/{id}/report")
    public ResponseEntity<Map<String, String>> reportCandidate(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID id,
            @RequestBody(required = false) Map<String, String> body) {
        String reason = (body != null && body.containsKey("reason")) ? body.get("reason") : "Objectionable Content";
        String remarks = (body != null && body.containsKey("remarks")) ? body.get("remarks") : null;
        profileService.reportProfile(userId, id, reason, remarks);
        return ResponseEntity.ok(Map.of("status", "success", "message", "Profile reported and hidden from discovery."));
    }

    /**
     * Block a candidate user from discovery and future interactions.
     * Complies with Apple Guideline 1.2 & Google Play UGC Policies.
     */
    @PostMapping("/{id}/block")
    public ResponseEntity<Map<String, String>> blockCandidate(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID id,
            @RequestBody(required = false) Map<String, String> body) {
        String reason = (body != null && body.containsKey("reason")) ? body.get("reason") : "Direct Block";
        String remarks = (body != null && body.containsKey("remarks")) ? body.get("remarks") : null;
        profileService.blockProfile(userId, id, reason, remarks);
        return ResponseEntity.ok(Map.of("status", "success", "message", "User blocked successfully."));
    }

    /**
     * Unblock a previously blocked or reported candidate.
     */
    @PostMapping("/{id}/unblock")
    public ResponseEntity<Map<String, Object>> unblockCandidate(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID id) {
        boolean unblocked = profileService.unblockUser(userId, id);
        return ResponseEntity.ok(Map.of(
                "success", unblocked,
                "message", unblocked ? "User unblocked successfully." : "User could not be unblocked."
        ));
    }

    /**
     * Retrieve all accounts blocked or reported by the current user.
     */
    @GetMapping("/blocked")
    public ResponseEntity<List<Map<String, Object>>> getBlockedAndReportedUsers(
            @AuthenticationPrincipal UUID userId) {
        List<Map<String, Object>> list = profileService.getBlockedAndReportedUsers(userId);
        return ResponseEntity.ok(list);
    }
}
