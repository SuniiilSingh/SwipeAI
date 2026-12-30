package com.match.SwipeAI.service.engine;

import com.match.SwipeAI.dto.RecommendationDto;
import com.match.SwipeAI.enums.ActionType;
import com.match.SwipeAI.enums.DietaryPreference;
import com.match.SwipeAI.enums.Gender;
import com.match.SwipeAI.model.DesireProfile;
import com.match.SwipeAI.model.Interaction;
import com.match.SwipeAI.model.Profile;
import com.match.SwipeAI.model.User;
import com.match.SwipeAI.repository.FriendVouchRepository;
import com.match.SwipeAI.repository.InteractionRepository;
import com.match.SwipeAI.repository.ProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.Period;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Pure multi-dimensional profile & preference scoring engine shared by both the
 * internal Discovery Feed and Recommendation APIs (zero circular dependencies).
 */
@Service
@RequiredArgsConstructor
public class RecommendationScoringEngine {

    private final ProfileRepository profileRepository;
    private final InteractionRepository interactionRepository;
    private final FriendVouchRepository friendVouchRepository;
    private final CosmicChemistryEngine cosmicChemistryEngine;

    public record LearnedAffinity(
            int likesCount,
            Set<String> positiveInterestTokens,
            Set<String> positiveOccupations,
            Set<DietaryPreference> positiveDiets,
            List<String> summaryTraits
    ) {}

    public record ViewerContext(
            User viewer,
            Profile viewerProfile,
            DesireProfile desire,
            boolean hasConfiguredDesire,
            int viewerAge,
            int minAge,
            int maxAge,
            int maxDistKm,
            RecommendationDto.RecommendationWeights weights,
            LearnedAffinity affinity,
            Set<UUID> interactedTargetIds
    ) {}

    public record CandidateScoreResult(
            int recommendationPercent,
            String tierLabel,
            int learnedDelta,
            List<String> reasons,
            List<RecommendationDto.DimensionScoreDto> dimensions
    ) {}

    private record ScoreDetail(int percent, String detail) {}

    /**
     * Precompute viewer profile context, inferred age/distance boundaries, and learned swipe affinity once per request.
     */
    public ViewerContext prepareViewerContext(
            User viewer,
            Profile viewerProfile,
            DesireProfile viewerDesire,
            RecommendationDto.RecommendationWeights rawWeights,
            boolean includeLearnedAffinity
    ) {
        boolean hasConfiguredDesire = viewerDesire != null && Boolean.TRUE.equals(viewerDesire.getIsConfigured());
        RecommendationDto.RecommendationWeights weights = normalizeWeights(rawWeights);

        List<Interaction> viewerInteractions = interactionRepository.findByActorId(viewer.getId());
        Set<UUID> interactedIds = viewerInteractions.stream()
                .map(Interaction::getTargetId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        LearnedAffinity affinity = includeLearnedAffinity
                ? buildLearnedAffinity(viewerInteractions)
                : new LearnedAffinity(0, Set.of(), Set.of(), Set.of(), List.of());

        int viewerAge = resolveAge(viewer);
        int minAge = resolveMinAge(viewer, viewerAge, viewerDesire, hasConfiguredDesire);
        int maxAge = resolveMaxAge(viewer, viewerAge, viewerDesire, hasConfiguredDesire);
        int maxDistKm = resolveMaxDistanceKm(viewerDesire, hasConfiguredDesire, viewerProfile);

        return new ViewerContext(
                viewer, viewerProfile, viewerDesire, hasConfiguredDesire,
                viewerAge, minAge, maxAge, maxDistKm,
                weights, affinity, interactedIds
        );
    }

    /**
     * Score an eligible candidate profile against the viewer's saved profile, optional Desire preferences,
     * and learned interaction history.
     */
    public CandidateScoreResult scoreCandidate(
            ViewerContext ctx,
            User candidate,
            Profile candidateProfile,
            double distanceKm,
            boolean isSharedCommunity
    ) {
        int candidateAge = resolveAge(candidate);
        List<String> reasons = new ArrayList<>();

        ScoreDetail interestsScore = scoreInterestsAndBio(
                ctx.viewerProfile(), ctx.desire(), ctx.hasConfiguredDesire(), candidateProfile, isSharedCommunity, reasons);
        ScoreDetail lifestyleScore = scoreLifestyle(
                ctx.viewerProfile(), ctx.desire(), ctx.hasConfiguredDesire(), candidateProfile, reasons);
        ScoreDetail intentScore = scoreIntentAndVibe(
                ctx.viewer(), ctx.viewerProfile(), ctx.desire(), ctx.hasConfiguredDesire(), candidate, candidateProfile, reasons);
        ScoreDetail careerScore = scoreCareerAndEducation(
                ctx.viewerProfile(), ctx.desire(), ctx.hasConfiguredDesire(), candidateProfile, reasons);
        ScoreDetail proximityScore = scoreAgeAndProximity(
                candidateAge, ctx.minAge(), ctx.maxAge(), distanceKm, ctx.maxDistKm(), isSharedCommunity, reasons);
        ScoreDetail trustCosmicScore = scoreTrustAndCosmic(
                ctx.viewerProfile(), candidate, candidateProfile, reasons);

        RecommendationDto.RecommendationWeights w = ctx.weights();
        double totalWeight = w.getInterests() + w.getLifestyle() + w.getIntent()
                + w.getCareer() + w.getProximity() + w.getTrustCosmic();

        double weightedAvg = (
                interestsScore.percent() * w.getInterests()
                        + lifestyleScore.percent() * w.getLifestyle()
                        + intentScore.percent() * w.getIntent()
                        + careerScore.percent() * w.getCareer()
                        + proximityScore.percent() * w.getProximity()
                        + trustCosmicScore.percent() * w.getTrustCosmic()
        ) / totalWeight;

        int learnedDelta = computeLearnedDelta(candidateProfile, ctx.affinity(), reasons);
        int finalPercent = (int) Math.round(Math.max(45.0, Math.min(99.0, weightedAvg + learnedDelta)));

        if (reasons.isEmpty()) {
            reasons.add("Balanced personality & lifestyle compatibility");
        }

        List<RecommendationDto.DimensionScoreDto> dimensions = List.of(
                dim("interests", "Interests & Vibe", interestsScore.percent(), w.getInterests(), interestsScore.detail()),
                dim("lifestyle", "Lifestyle & Habits", lifestyleScore.percent(), w.getLifestyle(), lifestyleScore.detail()),
                dim("intent", "Intent & Chemistry", intentScore.percent(), w.getIntent(), intentScore.detail()),
                dim("career", "Career & Ambition", careerScore.percent(), w.getCareer(), careerScore.detail()),
                dim("proximity", "Age & Proximity", proximityScore.percent(), w.getProximity(), proximityScore.detail()),
                dim("trustCosmic", "Trust & Cosmic", trustCosmicScore.percent(), w.getTrustCosmic(), trustCosmicScore.detail())
        );

        return new CandidateScoreResult(
                finalPercent,
                resolveTierLabel(finalPercent),
                learnedDelta,
                reasons.stream().distinct().limit(4).toList(),
                dimensions
        );
    }

    public RecommendationDto.PreferenceAnalysisSummary buildSummary(ViewerContext ctx, int evaluatedCount) {
        Profile vp = ctx.viewerProfile();
        DesireProfile vd = ctx.desire();
        boolean hasDesire = ctx.hasConfiguredDesire();

        String resolvedDiet = (hasDesire && vd.getDietaryHarmony() != null)
                ? vd.getDietaryHarmony()
                : (vp != null && vp.getDietaryPref() != null ? vp.getDietaryPref().name() : "ANY_DIET");
        String resolvedIntent = resolvePreferredIntent(ctx.viewer(), vp, vd, hasDesire);
        String sourceLabel = hasDesire ? "Custom Desires + Profile Analysis" : "Auto-Analyzed from Your Profile";
        String derivedSummary = buildDerivedSummary(
                ctx.viewerAge(), vp, ctx.minAge(), ctx.maxAge(), ctx.maxDistKm(), resolvedDiet, resolvedIntent);

        return RecommendationDto.PreferenceAnalysisSummary.builder()
                .hasConfiguredDesire(hasDesire)
                .preferenceSource(sourceLabel)
                .derivedSummary(derivedSummary)
                .viewerAge(ctx.viewerAge())
                .preferredMinAge(ctx.minAge())
                .preferredMaxAge(ctx.maxAge())
                .preferredMaxDistanceKm(ctx.maxDistKm())
                .preferredIntent(resolvedIntent)
                .preferredDiet(resolvedDiet)
                .viewerInterests(extractTagList(vp))
                .preferredProfessions(hasDesire && vd.getPreferredProfessions() != null ? vd.getPreferredProfessions() : List.of())
                .greenFlags(hasDesire && vd.getGreenFlags() != null ? vd.getGreenFlags() : List.of())
                .learnedAffinityTraits(ctx.affinity().summaryTraits())
                .pastLikesAnalyzed(ctx.affinity().likesCount())
                .totalCandidatesEvaluated(evaluatedCount)
                .activeWeights(ctx.weights())
                .build();
    }

    private ScoreDetail scoreInterestsAndBio(
            Profile viewerProfile,
            DesireProfile desire,
            boolean hasConfiguredDesire,
            Profile candidateProfile,
            boolean isSharedCommunity,
            List<String> reasons
    ) {
        Set<String> viewerTags = new HashSet<>(extractTagList(viewerProfile));
        Set<String> candidateTags = new HashSet<>(extractTagList(candidateProfile));
        List<String> shared = new ArrayList<>();

        for (String v : viewerTags) {
            for (String c : candidateTags) {
                if (v.equalsIgnoreCase(c) || v.toLowerCase().contains(c.toLowerCase()) || c.toLowerCase().contains(v.toLowerCase())) {
                    shared.add(c);
                    break;
                }
            }
        }

        int base = shared.size() >= 3 ? 95 : shared.size() == 2 ? 86 : shared.size() == 1 ? 76 : 60;
        if (!shared.isEmpty()) {
            reasons.add(shared.size() + " shared interest" + (shared.size() > 1 ? "s" : "") + ": "
                    + shared.stream().limit(3).collect(Collectors.joining(", ")));
        }

        String candidateText = ((candidateProfile != null && candidateProfile.getBio() != null ? candidateProfile.getBio() : "") + " "
                + (candidateProfile != null && candidateProfile.getInterests() != null ? candidateProfile.getInterests() : "") + " "
                + (candidateProfile != null && candidateProfile.getHobbies() != null ? candidateProfile.getHobbies() : "") + " "
                + (candidateProfile != null && candidateProfile.getProfilePromptAnswer() != null ? candidateProfile.getProfilePromptAnswer() : "")).toLowerCase();

        if (viewerProfile != null) {
            Set<String> viewerBioTokens = extractMeaningfulKeywords(
                    (viewerProfile.getBio() != null ? viewerProfile.getBio() : "") + " "
                            + (viewerProfile.getProfilePromptAnswer() != null ? viewerProfile.getProfilePromptAnswer() : "")
            );
            int bioHits = 0;
            for (String kw : viewerBioTokens) {
                if (candidateText.contains(kw)) bioHits++;
            }
            if (bioHits >= 2 && shared.isEmpty()) {
                base += 10;
                reasons.add("Bio & prompt keyword resonance");
            } else if (bioHits >= 1) {
                base += 4;
            }
        }

        int greenFlagHits = 0;
        if (hasConfiguredDesire && desire.getGreenFlags() != null) {
            for (String flag : desire.getGreenFlags()) {
                String clean = flag.replaceAll("[^a-zA-Z0-9 ]", "").trim().toLowerCase();
                if (clean.length() >= 3 && candidateText.contains(clean)) {
                    greenFlagHits++;
                    if (greenFlagHits == 1) reasons.add("Green flag: " + flag);
                }
            }
        }
        if (hasConfiguredDesire && desire.getNaturalLanguagePrompt() != null && !desire.getNaturalLanguagePrompt().isBlank()) {
            for (String token : desire.getNaturalLanguagePrompt().toLowerCase().split("[,\\s]+")) {
                if (token.length() >= 4 && candidateText.contains(token)) {
                    base += 4;
                    break;
                }
            }
        }
        if (isSharedCommunity) {
            base += 8;
            if (candidateProfile != null && candidateProfile.getMicroCircle() != null) {
                reasons.add("Same tribe: " + candidateProfile.getMicroCircle());
            }
        }
        int finalPct = Math.min(99, base + Math.min(8, greenFlagHits * 4));
        String detail = !shared.isEmpty()
                ? "Shared: " + shared.stream().limit(2).collect(Collectors.joining(", "))
                : (isSharedCommunity ? "Shared micro-circle resonance" : "Bio & interest alignment");
        return new ScoreDetail(finalPct, detail);
    }

    private ScoreDetail scoreLifestyle(
            Profile viewerProfile,
            DesireProfile desire,
            boolean hasConfiguredDesire,
            Profile candidateProfile,
            List<String> reasons
    ) {
        int score = 60;
        List<String> notes = new ArrayList<>();

        String desiredDiet = (hasConfiguredDesire && desire.getDietaryHarmony() != null)
                ? desire.getDietaryHarmony()
                : (viewerProfile != null && viewerProfile.getDietaryPref() != null ? viewerProfile.getDietaryPref().name() : "ANY_DIET");

        DietaryPreference candDiet = candidateProfile != null ? candidateProfile.getDietaryPref() : null;
        if ("ANY_DIET".equalsIgnoreCase(desiredDiet)) {
            score += 14;
        } else if (candDiet != null) {
            boolean exactOrVegMatch =
                    desiredDiet.equalsIgnoreCase(candDiet.name())
                    || ("VEG_SPECTRUM".equalsIgnoreCase(desiredDiet)
                        && (candDiet == DietaryPreference.PURE_VEG || candDiet == DietaryPreference.STRICT_JAIN || candDiet == DietaryPreference.VEGAN))
                    || ("EGGETARIAN_OR_VEG".equalsIgnoreCase(desiredDiet) && candDiet != DietaryPreference.NON_VEG)
                    || ("STRICT_JAIN_ONLY".equalsIgnoreCase(desiredDiet) && candDiet == DietaryPreference.STRICT_JAIN);
            if (exactOrVegMatch) {
                score += 18;
                notes.add("Diet match");
                reasons.add("Matches " + candDiet.name().replace('_', ' ').toLowerCase() + " preference");
            } else {
                score -= 10;
            }
        }

        String candSmoke = candidateProfile != null && candidateProfile.getSmokingHabit() != null
                ? candidateProfile.getSmokingHabit().toLowerCase() : "";
        boolean candNonSmoker = candSmoke.contains("non") || candSmoke.contains("never") || candSmoke.contains("quit") || candSmoke.isBlank();
        if (hasConfiguredDesire && desire.getSmokingComfort() != null && !"NO_PREFERENCE".equalsIgnoreCase(desire.getSmokingComfort())) {
            if ("NON_SMOKER_PREFERRED".equalsIgnoreCase(desire.getSmokingComfort())) {
                if (candNonSmoker) {
                    score += 10;
                    notes.add("Non-smoker");
                } else {
                    score -= 12;
                }
            } else {
                score += 8;
            }
        } else if (viewerProfile != null && viewerProfile.getSmokingHabit() != null && !viewerProfile.getSmokingHabit().isBlank()) {
            String viewerSmoke = viewerProfile.getSmokingHabit().toLowerCase();
            boolean viewerNonSmoker = viewerSmoke.contains("non") || viewerSmoke.contains("never") || viewerSmoke.contains("quit");
            if (viewerNonSmoker && candNonSmoker) {
                score += 10;
                notes.add("Both non-smokers");
                reasons.add("Both non-smokers");
            } else if (!viewerNonSmoker && !candNonSmoker) {
                score += 8;
                notes.add("Similar social habits");
            } else if (viewerNonSmoker) {
                score -= 10;
            } else {
                score += 5;
            }
        } else {
            score += 6;
        }

        String candDrink = candidateProfile != null && candidateProfile.getDrinkingHabit() != null
                ? candidateProfile.getDrinkingHabit().toLowerCase() : "";
        boolean candNonDrinker = candDrink.contains("non") || candDrink.contains("sober") || candDrink.contains("never") || candDrink.contains("teetotaler");
        if (hasConfiguredDesire && desire.getDrinkingComfort() != null && !"NO_PREFERENCE".equalsIgnoreCase(desire.getDrinkingComfort())) {
            if ("TEETOTALER_PREFERRED".equalsIgnoreCase(desire.getDrinkingComfort())) {
                if (candNonDrinker) {
                    score += 8;
                    notes.add("Teetotaler");
                } else {
                    score -= 8;
                }
            } else {
                score += 6;
            }
        } else if (viewerProfile != null && viewerProfile.getDrinkingHabit() != null && !viewerProfile.getDrinkingHabit().isBlank()) {
            String viewerDrink = viewerProfile.getDrinkingHabit().toLowerCase();
            boolean viewerNonDrinker = viewerDrink.contains("non") || viewerDrink.contains("sober") || viewerDrink.contains("never");
            if (viewerNonDrinker == candNonDrinker) {
                score += 8;
                notes.add(viewerNonDrinker ? "Teetotaler alignment" : "Social drinking sync");
            } else {
                score += 1;
            }
        } else {
            score += 6;
        }

        if (viewerProfile != null && candidateProfile != null && viewerProfile.getLivingStatus() != null
                && viewerProfile.getLivingStatus() == candidateProfile.getLivingStatus()) {
            score += 4;
            notes.add("Same living setup");
        }

        if (viewerProfile != null && candidateProfile != null
                && viewerProfile.getLanguagesSpoken() != null && candidateProfile.getLanguagesSpoken() != null) {
            Set<String> commonLang = new HashSet<>(viewerProfile.getLanguagesSpoken());
            commonLang.retainAll(candidateProfile.getLanguagesSpoken());
            if (!commonLang.isEmpty()) {
                score += 4;
                notes.add(commonLang.iterator().next());
            }
        }

        int finalPct = Math.max(40, Math.min(99, score));
        String detail = notes.isEmpty() ? "Compatible daily rhythm" : String.join(" • ", notes);
        return new ScoreDetail(finalPct, detail);
    }

    private ScoreDetail scoreIntentAndVibe(
            User viewer,
            Profile viewerProfile,
            DesireProfile desire,
            boolean hasConfiguredDesire,
            User candidate,
            Profile candidateProfile,
            List<String> reasons
    ) {
        int score = 68;
        String preferredIntent = resolvePreferredIntent(viewer, viewerProfile, desire, hasConfiguredDesire);
        String candIntent = candidateProfile != null && candidateProfile.getRelationshipIntent() != null
                ? candidateProfile.getRelationshipIntent()
                : (candidate.getIntent() != null ? candidate.getIntent().name() : "");

        String intentDetail = "Aligned dating wavelength";
        if (!preferredIntent.equalsIgnoreCase("ANY") && !candIntent.isBlank()) {
            if (candIntent.toLowerCase().contains(preferredIntent.toLowerCase())
                    || preferredIntent.toLowerCase().contains(candIntent.toLowerCase())) {
                score += 20;
                intentDetail = "Mutual intent: " + candIntent.replace('_', ' ');
                reasons.add("Aligned on " + candIntent.replace('_', ' ').toLowerCase());
            } else {
                score -= 6;
                intentDetail = "Distinct pace: " + candIntent.replace('_', ' ');
            }
        } else {
            score += 12;
        }

        String viewerVibe = (hasConfiguredDesire && desire.getWeekendVibe() != null)
                ? desire.getWeekendVibe().toLowerCase()
                : (viewerProfile != null && viewerProfile.getVacationPreference() != null
                    ? viewerProfile.getVacationPreference().toLowerCase()
                    : "");
        if (!viewerVibe.isBlank() && candidateProfile != null && candidateProfile.getVacationPreference() != null) {
            String vac = candidateProfile.getVacationPreference().toLowerCase();
            if ((viewerVibe.contains("mountain") && vac.contains("mountain"))
                    || (viewerVibe.contains("beach") && vac.contains("beach"))
                    || viewerVibe.contains("both")
                    || vac.contains("both")) {
                score += 10;
                if (!hasConfiguredDesire) {
                    reasons.add("Shared getaway vibe (" + candidateProfile.getVacationPreference() + ")");
                }
            } else {
                score += 4;
            }
        } else {
            score += 6;
        }

        return new ScoreDetail(Math.max(45, Math.min(99, score)), intentDetail);
    }

    private ScoreDetail scoreCareerAndEducation(
            Profile viewerProfile,
            DesireProfile desire,
            boolean hasConfiguredDesire,
            Profile candidateProfile,
            List<String> reasons
    ) {
        int score = 68;
        String candCareer = candidateProfile == null ? "" : ((candidateProfile.getOccupation() != null ? candidateProfile.getOccupation() : "") + " "
                + (candidateProfile.getJob() != null ? candidateProfile.getJob() : "") + " "
                + (candidateProfile.getCompany() != null ? candidateProfile.getCompany() : "")).trim();
        String candLower = candCareer.toLowerCase();

        boolean matchedPreferred = false;
        if (hasConfiguredDesire && desire.getPreferredProfessions() != null && !desire.getPreferredProfessions().isEmpty()) {
            for (String prof : desire.getPreferredProfessions()) {
                String clean = prof.toLowerCase().trim();
                if (!clean.isEmpty() && (candLower.contains(clean) || (!candLower.isEmpty() && clean.contains(candLower)))) {
                    score += 24;
                    matchedPreferred = true;
                    reasons.add("Career preference match: " + prof);
                    break;
                }
            }
        } else if (viewerProfile != null) {
            Set<String> viewerCareerTokens = extractMeaningfulKeywords(
                    (viewerProfile.getOccupation() != null ? viewerProfile.getOccupation() : "") + " "
                            + (viewerProfile.getJob() != null ? viewerProfile.getJob() : "")
            );
            boolean peerFieldMatch = viewerCareerTokens.stream().anyMatch(candLower::contains);
            if (peerFieldMatch && candidateProfile != null) {
                score += 18;
                matchedPreferred = true;
                String roleLabel = candidateProfile.getOccupation() != null ? candidateProfile.getOccupation() : candidateProfile.getJob();
                reasons.add("Similar career track (" + roleLabel + ")");
            } else if (!candCareer.isBlank()) {
                score += 10;
            }

            if (viewerProfile.getEducation() != null && candidateProfile != null && candidateProfile.getEducation() != null
                    && viewerProfile.getEducation().equalsIgnoreCase(candidateProfile.getEducation())) {
                score += 6;
            }
        } else if (!candCareer.isBlank()) {
            score += 12;
        }

        if (candidateProfile != null && candidateProfile.getVerifiedOrgName() != null && !candidateProfile.getVerifiedOrgName().isBlank()) {
            score += 8;
        }
        if (candidateProfile != null && candidateProfile.getEducation() != null && !candidateProfile.getEducation().isBlank()) {
            score += 5;
        }

        String detail = matchedPreferred
                ? "Strong career alignment"
                : (!candCareer.isBlank() ? candCareer : "Academic & career profile");
        return new ScoreDetail(Math.max(50, Math.min(99, score)), detail);
    }

    private ScoreDetail scoreAgeAndProximity(
            int candidateAge,
            int minAge,
            int maxAge,
            double distanceKm,
            int maxDistKm,
            boolean isSharedCommunity,
            List<String> reasons
    ) {
        int ageScore;
        if (candidateAge >= minAge && candidateAge <= maxAge) {
            ageScore = 100;
        } else {
            int diff = candidateAge < minAge ? (minAge - candidateAge) : (candidateAge - maxAge);
            ageScore = Math.max(45, 100 - diff * 10);
        }

        double effectiveDist = isSharedCommunity ? Math.min(5.0, distanceKm) : distanceKm;
        int distScore;
        if (effectiveDist <= 3.0) {
            distScore = 99;
            reasons.add(String.format("Only %.1f km away • Age %d", distanceKm, candidateAge));
        } else if (effectiveDist <= maxDistKm) {
            double ratio = effectiveDist / Math.max(1.0, maxDistKm);
            distScore = (int) Math.round(96.0 - ratio * 22.0);
        } else {
            double excessRatio = (effectiveDist - maxDistKm) / Math.max(10.0, maxDistKm);
            distScore = (int) Math.max(40, Math.round(70.0 - excessRatio * 20.0));
        }

        int combined = (int) Math.round(0.45 * ageScore + 0.55 * distScore);
        String detail = String.format("Age %d • %.1f km away", candidateAge, distanceKm);
        return new ScoreDetail(Math.max(45, Math.min(99, combined)), detail);
    }

    private ScoreDetail scoreTrustAndCosmic(Profile viewerProfile, User candidate, Profile candidateProfile, List<String> reasons) {
        int trust = 72;
        if (Boolean.TRUE.equals(candidate.getFaceVerified())) trust += 10;
        if (Boolean.TRUE.equals(candidate.getDigilockerVerified())) trust += 8;
        if (candidateProfile != null && candidateProfile.getVerifiedOrgName() != null && !candidateProfile.getVerifiedOrgName().isBlank()) trust += 5;

        long vouchCount = friendVouchRepository.findTop5ByTargetUserIdAndApprovedTrueOrderByCreatedAtDesc(candidate.getId()).size();
        if (vouchCount > 0) {
            trust += 5;
            reasons.add(vouchCount + " friend vouch" + (vouchCount > 1 ? "es" : "") + " verified");
        }

        String viewerSign = viewerProfile != null ? (viewerProfile.getSunSign() != null ? viewerProfile.getSunSign() : viewerProfile.getZodiacSign()) : null;
        String candSign = candidateProfile != null ? (candidateProfile.getSunSign() != null ? candidateProfile.getSunSign() : candidateProfile.getZodiacSign()) : null;
        int cosmic = cosmicChemistryEngine.calculateSynergy(viewerSign, candSign);

        int blended = (int) Math.round(0.60 * Math.min(99, trust) + 0.40 * cosmic);
        String detail = "Trust & Cosmic synergy (" + cosmic + "%)";
        return new ScoreDetail(Math.max(55, Math.min(99, blended)), detail);
    }

    private LearnedAffinity buildLearnedAffinity(List<Interaction> interactions) {
        List<Interaction> likes = interactions.stream()
                .filter(i -> i.getActionType() == ActionType.LIKE
                        || i.getActionType() == ActionType.SUPER_CHAI
                        || i.getActionType() == ActionType.SUPER_SPARK)
                .toList();
        if (likes.isEmpty()) {
            return new LearnedAffinity(0, Set.of(), Set.of(), Set.of(), List.of());
        }

        List<UUID> likedIds = likes.stream().map(Interaction::getTargetId).filter(Objects::nonNull).toList();
        Map<String, Integer> tokenFreq = new HashMap<>();
        Set<String> occupations = new HashSet<>();
        Set<DietaryPreference> diets = new HashSet<>();

        for (Profile p : profileRepository.findAllById(likedIds)) {
            for (String tag : extractTagList(p)) {
                tokenFreq.merge(tag.toLowerCase(), 1, Integer::sum);
            }
            if (p.getOccupation() != null && !p.getOccupation().isBlank()) {
                occupations.add(p.getOccupation().trim().toLowerCase());
            }
            if (p.getDietaryPref() != null) {
                diets.add(p.getDietaryPref());
            }
        }

        List<String> topTraits = tokenFreq.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .limit(5)
                .map(Map.Entry::getKey)
                .toList();

        return new LearnedAffinity(likes.size(), tokenFreq.keySet(), occupations, diets, topTraits);
    }

    private int computeLearnedDelta(Profile candidateProfile, LearnedAffinity affinity, List<String> reasons) {
        if (affinity.likesCount() == 0 || candidateProfile == null) return 0;
        int boost = 0;
        List<String> matched = new ArrayList<>();

        for (String tag : extractTagList(candidateProfile)) {
            if (affinity.positiveInterestTokens().contains(tag.toLowerCase())) {
                boost += 2;
                matched.add(tag);
            }
        }
        if (candidateProfile.getOccupation() != null
                && affinity.positiveOccupations().contains(candidateProfile.getOccupation().trim().toLowerCase())) {
            boost += 2;
        }
        if (candidateProfile.getDietaryPref() != null && affinity.positiveDiets().contains(candidateProfile.getDietaryPref())) {
            boost += 1;
        }

        int capped = Math.min(6, boost);
        if (capped > 0 && !matched.isEmpty()) {
            reasons.add("Matches your swipe pattern (" + matched.get(0) + ")");
        }
        return capped;
    }

    private RecommendationDto.RecommendationWeights normalizeWeights(RecommendationDto.RecommendationWeights raw) {
        if (raw == null) return RecommendationDto.RecommendationWeights.builder().build();
        int i = positiveOrZero(raw.getInterests(), 25);
        int l = positiveOrZero(raw.getLifestyle(), 20);
        int it = positiveOrZero(raw.getIntent(), 20);
        int c = positiveOrZero(raw.getCareer(), 15);
        int p = positiveOrZero(raw.getProximity(), 12);
        int tc = positiveOrZero(raw.getTrustCosmic(), 8);
        if (i + l + it + c + p + tc == 0) return RecommendationDto.RecommendationWeights.builder().build();
        return RecommendationDto.RecommendationWeights.builder()
                .interests(i).lifestyle(l).intent(it).career(c).proximity(p).trustCosmic(tc)
                .build();
    }

    private int positiveOrZero(Integer val, int fallback) {
        if (val == null) return fallback;
        return Math.max(0, Math.min(100, val));
    }

    private RecommendationDto.DimensionScoreDto dim(String key, String label, int percent, int weight, String detail) {
        return RecommendationDto.DimensionScoreDto.builder()
                .key(key).label(label).percent(percent).weight(weight).detail(detail)
                .build();
    }

    private String resolveTierLabel(int percent) {
        if (percent >= 90) return "Soulmate Pick";
        if (percent >= 82) return "Top Recommendation";
        if (percent >= 72) return "Strong Match";
        return "Worth Exploring";
    }

    private int resolveMinAge(User viewer, int viewerAge, DesireProfile desire, boolean hasConfiguredDesire) {
        if (hasConfiguredDesire && desire.getMinAge() != null) return desire.getMinAge();
        int offset = viewer.getGender() == Gender.MALE ? 6 : 4;
        return Math.max(18, viewerAge - offset);
    }

    private int resolveMaxAge(User viewer, int viewerAge, DesireProfile desire, boolean hasConfiguredDesire) {
        if (hasConfiguredDesire && desire.getMaxAge() != null) return desire.getMaxAge();
        int offset = viewer.getGender() == Gender.MALE ? 4 : 6;
        return Math.min(75, viewerAge + offset);
    }

    private int resolveMaxDistanceKm(DesireProfile desire, boolean hasConfiguredDesire, Profile profile) {
        if (hasConfiguredDesire && desire.getMaxDistanceKm() != null && desire.getMaxDistanceKm() > 0) {
            return desire.getMaxDistanceKm();
        }
        if (profile != null && profile.getMaxDistanceKm() != null && profile.getMaxDistanceKm() > 0) {
            return profile.getMaxDistanceKm();
        }
        return 50;
    }

    private String resolvePreferredIntent(User viewer, Profile viewerProfile, DesireProfile desire, boolean hasConfiguredDesire) {
        if (hasConfiguredDesire && desire.getRelationshipIntentMatch() != null && !"ANY".equalsIgnoreCase(desire.getRelationshipIntentMatch())) {
            return desire.getRelationshipIntentMatch();
        }
        if (viewerProfile != null && viewerProfile.getRelationshipIntent() != null && !viewerProfile.getRelationshipIntent().isBlank()) {
            return viewerProfile.getRelationshipIntent();
        }
        if (viewer != null && viewer.getIntent() != null) {
            return viewer.getIntent().name();
        }
        return "ANY";
    }

    private String buildDerivedSummary(
            int viewerAge,
            Profile viewerProfile,
            int minAge,
            int maxAge,
            int maxDistKm,
            String diet,
            String intent
    ) {
        List<String> parts = new ArrayList<>();
        parts.add("Profile age " + viewerAge + " → " + minAge + "–" + maxAge);
        if (viewerProfile != null && viewerProfile.getCity() != null && !viewerProfile.getCity().isBlank()) {
            parts.add(viewerProfile.getCity() + " (" + maxDistKm + " km)");
        }
        if (!"ANY_DIET".equalsIgnoreCase(diet)) parts.add(diet.replace('_', ' '));
        if (!"ANY".equalsIgnoreCase(intent)) parts.add(intent.replace('_', ' '));
        if (viewerProfile != null && viewerProfile.getSmokingHabit() != null && !viewerProfile.getSmokingHabit().isBlank()) {
            parts.add(viewerProfile.getSmokingHabit());
        }
        return String.join(" • ", parts);
    }

    private Set<String> extractMeaningfulKeywords(String raw) {
        if (raw == null || raw.isBlank()) return Set.of();
        Set<String> stop = Set.of("with", "that", "this", "from", "have", "your", "about", "into", "over", "love", "like", "always", "looking");
        Set<String> out = new HashSet<>();
        for (String token : raw.toLowerCase().split("[^a-z0-9]+")) {
            if (token.length() >= 4 && !stop.contains(token)) out.add(token);
        }
        return out;
    }

    private int resolveAge(User user) {
        if (user == null || user.getBirthDate() == null) return 25;
        return Math.max(18, Period.between(user.getBirthDate(), LocalDate.now()).getYears());
    }

    private List<String> extractTagList(Profile p) {
        if (p == null) return List.of();
        List<String> tags = new ArrayList<>();
        appendSplit(tags, p.getInterests());
        appendSplit(tags, p.getHobbies());
        return tags.stream().distinct().toList();
    }

    private void appendSplit(List<String> out, String raw) {
        if (raw == null || raw.isBlank()) return;
        for (String item : raw.split(",")) {
            String clean = item.replaceAll("[^a-zA-Z0-9 &+]", "").trim();
            if (!clean.isBlank()) out.add(clean);
        }
    }
}
