package com.match.SwipeAI.controller;

import com.match.SwipeAI.dto.DiscoveryDto;
import com.match.SwipeAI.dto.RecommendationDto;
import com.match.SwipeAI.service.DiscoveryService;
import com.match.SwipeAI.service.engine.RecommendationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * Discovery Feed and High-Intent Recommendation Controller.
 * Enforces the 25 profile/day anti-fatigue hard cap, applies Shadow Shield contact filtering,
 * and ranks candidates using the multi-objective formula.
 */
@CrossOrigin
@RestController
@RequestMapping("/v1/discovery")
@RequiredArgsConstructor
public class DiscoveryController {

    private final DiscoveryService discoveryService;
    private final RecommendationService recommendationService;

    /**
     * Fetch the daily capped discovery feed for the viewing user.
     *
     * @param userId Authenticated user UUID
     * @param request Filters for distance, dietary preferences, intent, and micro-circles
     * @return Ranked candidate cards and remaining daily swipes
     */
    @PostMapping("/feed")
    public ResponseEntity<DiscoveryDto.DiscoveryFeedResponse> getFeed(
            @AuthenticationPrincipal UUID userId,
            @RequestBody(required = false) DiscoveryDto.DiscoveryFeedRequest request) {
        if (request == null) {
            request = new DiscoveryDto.DiscoveryFeedRequest();
        }
        DiscoveryDto.DiscoveryFeedResponse response = discoveryService.getDiscoveryFeed(userId, request);
        return ResponseEntity.ok(response);
    }

    /**
     * Record a high-intent interaction (Like, Pass, or Super Chai) anchored to a prompt, photo, or voice note.
     * Automatically triggers a new Match in PENDING_ICEBREAKER state if reciprocal like exists.
     *
     * @param userId Authenticated user UUID
     * @param request Target ID, action type, context type, target ID, and comment
     * @return Match status and remaining daily swipes
     */
    @PostMapping("/interact")
    public ResponseEntity<DiscoveryDto.InteractionResponse> recordInteraction(
            @AuthenticationPrincipal UUID userId,
            @RequestBody DiscoveryDto.InteractionRequest request) {
        DiscoveryDto.InteractionResponse response = discoveryService.recordInteraction(userId, request);
        return ResponseEntity.ok(response);
    }

    /**
     * Retrieve available Micro-Community lifestyle circles (e.g. Koramangala Tech, DMRC Yellow Line).
     *
     * @return List of active micro-circles with member counts
     */
    @GetMapping("/circles")
    public ResponseEntity<List<DiscoveryDto.CircleDto>> getMicroCircles(@RequestParam(required = false) String city) {
        List<DiscoveryDto.CircleDto> circles = discoveryService.getMicroCircles(city);
        return ResponseEntity.ok(circles);
    }

    /**
     * Retrieve profiles of users who liked the authenticated user (incoming sparks/likes).
     */
    @GetMapping("/likes-received")
    public ResponseEntity<List<DiscoveryDto.CandidateCardDto>> getLikesReceived(
            @AuthenticationPrincipal UUID userId) {
        List<DiscoveryDto.CandidateCardDto> likes = discoveryService.getLikesReceived(userId);
        return ResponseEntity.ok(likes);
    }

    /**
     * Check authenticated user's daily free Spark Note (1/day) quota.
     */
    @GetMapping("/spark-note/quota")
    public ResponseEntity<DiscoveryDto.SparkNoteQuotaDto> getSparkNoteQuota(
            @AuthenticationPrincipal UUID userId) {
        DiscoveryDto.SparkNoteQuotaDto quota = discoveryService.getSparkNoteQuota(userId);
        return ResponseEntity.ok(quota);
    }

    @PostMapping("/boost/activate")
    public ResponseEntity<java.util.Map<String, Object>> activateBoost(@AuthenticationPrincipal UUID userId) {
        return ResponseEntity.ok(discoveryService.activateSpotlightBoost(userId));
    }

    @PostMapping("/rewind")
    public ResponseEntity<java.util.Map<String, Object>> rewindLastPass(@AuthenticationPrincipal UUID userId) {
        return ResponseEntity.ok(discoveryService.rewindLastPass(userId));
    }

    @PostMapping("/peek-like")
    public ResponseEntity<java.util.Map<String, Object>> peekLike(
            @AuthenticationPrincipal UUID userId,
            @RequestBody(required = false) java.util.Map<String, String> body) {
        UUID targetId = (body != null && body.get("targetUserId") != null)
                ? UUID.fromString(body.get("targetUserId"))
                : null;
        return ResponseEntity.ok(discoveryService.peekIncomingLike(userId, targetId));
    }

    @GetMapping("/openers/{targetUserId}")
    public ResponseEntity<java.util.Map<String, Object>> getPersonalizedOpeners(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID targetUserId) {
        List<String> openers = discoveryService.getPersonalizedOpeners(userId, targetUserId);
        return ResponseEntity.ok(java.util.Map.of("openers", openers));
    }

    @GetMapping("/voice-speed-date")
    public ResponseEntity<List<java.util.Map<String, Object>>> getVoiceSpeedDate(@AuthenticationPrincipal UUID userId) {
        return ResponseEntity.ok(discoveryService.getVoiceSpeedDateCandidates(userId));
    }

    @PostMapping("/voice-speed-date/respond")
    public ResponseEntity<java.util.Map<String, Object>> respondVoiceSpeedDate(
            @AuthenticationPrincipal UUID userId,
            @RequestBody DiscoveryDto.InteractionRequest request) {
        DiscoveryDto.InteractionResponse resp = discoveryService.recordInteraction(userId, request);
        String revealedName = null;
        String revealedPhoto = null;
        if (resp.isMatch() && request.getTargetId() != null) {
            var targetRes = discoveryService.getVoiceRevealDetails(request.getTargetId());
            revealedName = targetRes.get("displayName");
            revealedPhoto = targetRes.get("photo1");
        }
        java.util.Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("isMatch", resp.isMatch());
        out.put("matchId", resp.getMatchId());
        out.put("message", resp.getMessage());
        out.put("revealedName", revealedName);
        out.put("revealedPhoto", revealedPhoto);
        return ResponseEntity.ok(out);
    }

    /**
     * Analyze viewer profile, Desire preferences, and interaction history to recommend best profiles
     * ranked by Preference Match percentage with per-dimension percentage breakdowns.
     */
    @GetMapping("/recommendations")
    public ResponseEntity<RecommendationDto.RecommendationsResponse> getRecommendations(
            @AuthenticationPrincipal UUID userId,
            @RequestParam(required = false) Integer limit,
            @RequestParam(required = false) Integer minMatchPercent) {
        RecommendationDto.RecommendationRequest request = RecommendationDto.RecommendationRequest.builder()
                .limit(limit)
                .minMatchPercent(minMatchPercent)
                .build();
        return ResponseEntity.ok(recommendationService.getRecommendations(userId, request));
    }

    @PostMapping("/recommendations")
    public ResponseEntity<RecommendationDto.RecommendationsResponse> calculateRecommendations(
            @AuthenticationPrincipal UUID userId,
            @RequestBody(required = false) RecommendationDto.RecommendationRequest request) {
        return ResponseEntity.ok(recommendationService.getRecommendations(userId, request));
    }
}
