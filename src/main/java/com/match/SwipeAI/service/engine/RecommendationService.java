package com.match.SwipeAI.service.engine;

import com.match.SwipeAI.dto.DiscoveryDto;
import com.match.SwipeAI.dto.RecommendationDto;
import com.match.SwipeAI.model.DesireProfile;
import com.match.SwipeAI.model.Profile;
import com.match.SwipeAI.model.User;
import com.match.SwipeAI.repository.DesireProfileRepository;
import com.match.SwipeAI.repository.ProfileRepository;
import com.match.SwipeAI.repository.UserRepository;
import com.match.SwipeAI.service.DiscoveryService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Orchestrates full-pool preference-ranked recommendations using {@link RecommendationScoringEngine}.
 */
@Service
@RequiredArgsConstructor
public class RecommendationService {

    private final UserRepository userRepository;
    private final ProfileRepository profileRepository;
    private final DesireProfileRepository desireProfileRepository;
    private final DiscoveryService discoveryService;
    private final ShadowShieldService shadowShieldService;
    private final MultiObjectiveMatchEngine matchEngine;
    private final RecommendationScoringEngine scoringEngine;

    private record RankedEntry(
            User user,
            Profile profile,
            double distanceKm,
            boolean isSharedCommunity,
            RecommendationScoringEngine.CandidateScoreResult score
    ) {}

    /**
     * Generate preference-ranked profile recommendations for the authenticated user.
     */
    @Transactional(readOnly = true)
    public RecommendationDto.RecommendationsResponse getRecommendations(
            UUID viewerId,
            RecommendationDto.RecommendationRequest request) {
        if (request == null) {
            request = new RecommendationDto.RecommendationRequest();
        }

        User viewer = userRepository.findById(viewerId)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));
        Profile viewerProfile = profileRepository.findById(viewerId).orElse(null);
        DesireProfile viewerDesire = desireProfileRepository.findById(viewerId).orElse(null);

        boolean useLearnedAffinity = request.getIncludeLearnedAffinity() == null || request.getIncludeLearnedAffinity();
        RecommendationScoringEngine.ViewerContext ctx = scoringEngine.prepareViewerContext(
                viewer, viewerProfile, viewerDesire, request.getWeights(), useLearnedAffinity);

        Double viewerLat = request.getLatitude() != null ? request.getLatitude() : viewer.getLatitude();
        Double viewerLon = request.getLongitude() != null ? request.getLongitude() : viewer.getLongitude();
        List<String> viewerCommunities = discoveryService.extractUserMicroCircles(viewerProfile);

        List<Profile> allProfiles = profileRepository.findAll();
        Map<UUID, User> usersById = userRepository.findAllById(
                allProfiles.stream().map(Profile::getUserId).filter(Objects::nonNull).toList()
        ).stream().collect(Collectors.toMap(User::getId, u -> u, (a, b) -> a));

        List<RankedEntry> ranked = new ArrayList<>();
        int evaluatedCount = 0;

        for (Profile candidateProfile : allProfiles) {
            UUID candidateId = candidateProfile.getUserId();
            if (candidateId == null || candidateId.equals(viewerId)) continue;
            if (ctx.interactedTargetIds().contains(candidateId)) continue;

            User candidate = usersById.get(candidateId);
            if (candidate == null || Boolean.TRUE.equals(candidate.getIsIncognito())) continue;
            if (!discoveryService.isGenderAndInterestMatch(viewer, viewerProfile, candidate, candidateProfile)) continue;
            if (isCatfishOrRejected(candidate, candidateProfile)) continue;
            if (shadowShieldService.isShielded(viewer, viewerProfile, candidate, candidateProfile)) continue;

            evaluatedCount++;
            double distanceKm = matchEngine.calculateDistanceWithContext(
                    viewerLat, viewerLon, viewerProfile,
                    candidate.getLatitude(), candidate.getLongitude(), candidateProfile
            );
            boolean isSharedCommunity = discoveryService.hasSharedCommunityMatch(
                    viewerCommunities,
                    discoveryService.extractUserMicroCircles(candidateProfile)
            );

            RecommendationScoringEngine.CandidateScoreResult score = scoringEngine.scoreCandidate(
                    ctx, candidate, candidateProfile, distanceKm, isSharedCommunity);

            if (request.getMinMatchPercent() != null && score.recommendationPercent() < request.getMinMatchPercent()) {
                continue;
            }
            ranked.add(new RankedEntry(candidate, candidateProfile, distanceKm, isSharedCommunity, score));
        }

        ranked.sort(
                Comparator.comparingInt((RankedEntry e) -> e.score().recommendationPercent()).reversed()
                        .thenComparing(e -> e.isSharedCommunity() ? 0 : 1)
                        .thenComparingDouble(RankedEntry::distanceKm)
        );

        int limit = (request.getLimit() != null && request.getLimit() > 0)
                ? Math.min(100, request.getLimit())
                : 25;

        List<RecommendationDto.RecommendedProfileDto> recommendations = new ArrayList<>();
        int rank = 1;
        for (RankedEntry entry : ranked.stream().limit(limit).toList()) {
            RecommendationScoringEngine.CandidateScoreResult sc = entry.score();
            DiscoveryDto.CandidateCardDto card = discoveryService.buildCandidateCard(
                    viewerId,
                    entry.user(),
                    entry.profile(),
                    entry.distanceKm(),
                    sc.recommendationPercent(),
                    sc.recommendationPercent(),
                    sc.reasons(),
                    entry.isSharedCommunity()
            );
            recommendations.add(RecommendationDto.RecommendedProfileDto.builder()
                    .userId(entry.user().getId())
                    .rank(rank++)
                    .recommendationPercent(sc.recommendationPercent())
                    .tierLabel(sc.tierLabel())
                    .learnedAffinityDelta(sc.learnedDelta())
                    .matchReasons(sc.reasons())
                    .dimensionBreakdown(sc.dimensions())
                    .profile(card)
                    .build());
        }

        return RecommendationDto.RecommendationsResponse.builder()
                .status("success")
                .analysis(scoringEngine.buildSummary(ctx, evaluatedCount))
                .recommendations(recommendations)
                .build();
    }

    private boolean isCatfishOrRejected(User candidate, Profile candidateProfile) {
        return "REJECTED".equalsIgnoreCase(candidateProfile.getVerificationStatus())
                || "MISMATCH_DETECTED".equalsIgnoreCase(candidate.getLivenessStatus())
                || "PRIMARY_PHOTO_FAILED".equalsIgnoreCase(candidate.getLivenessStatus());
    }
}
