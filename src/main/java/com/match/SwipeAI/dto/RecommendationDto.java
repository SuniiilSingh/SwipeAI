package com.match.SwipeAI.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.UUID;

/**
 * Data Transfer Objects for Profile & Preference-Weighted Recommendation Engine.
 */
public class RecommendationDto {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RecommendationWeights {
        @Builder.Default
        private Integer interests = 25;
        @Builder.Default
        private Integer lifestyle = 20;
        @Builder.Default
        private Integer intent = 20;
        @Builder.Default
        private Integer career = 15;
        @Builder.Default
        private Integer proximity = 12;
        @Builder.Default
        private Integer trustCosmic = 8;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RecommendationRequest {
        private Double latitude;
        private Double longitude;
        private Integer limit;
        private Integer minMatchPercent;
        private Boolean includeLearnedAffinity;
        private RecommendationWeights weights;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DimensionScoreDto {
        private String key;
        private String label;
        private int percent;
        private int weight;
        private String detail;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PreferenceAnalysisSummary {
        private boolean hasConfiguredDesire;
        private String preferenceSource;
        private String derivedSummary;
        private int viewerAge;
        private int preferredMinAge;
        private int preferredMaxAge;
        private int preferredMaxDistanceKm;
        private String preferredIntent;
        private String preferredDiet;
        private List<String> viewerInterests;
        private List<String> preferredProfessions;
        private List<String> greenFlags;
        private List<String> learnedAffinityTraits;
        private int pastLikesAnalyzed;
        private int totalCandidatesEvaluated;
        private RecommendationWeights activeWeights;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RecommendedProfileDto {
        private UUID userId;
        private int rank;
        private int recommendationPercent;
        private String tierLabel;
        private int learnedAffinityDelta;
        private List<String> matchReasons;
        private List<DimensionScoreDto> dimensionBreakdown;
        private DiscoveryDto.CandidateCardDto profile;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RecommendationsResponse {
        private String status;
        private PreferenceAnalysisSummary analysis;
        private List<RecommendedProfileDto> recommendations;
    }
}
