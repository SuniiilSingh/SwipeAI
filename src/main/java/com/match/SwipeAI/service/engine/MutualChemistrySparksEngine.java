package com.match.SwipeAI.service.engine;

import com.match.SwipeAI.dto.MatchDto;
import com.match.SwipeAI.enums.DietaryPreference;
import com.match.SwipeAI.enums.LivingStatus;
import com.match.SwipeAI.model.FriendVouch;
import com.match.SwipeAI.model.Profile;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Alternative 1: Algorithmic Mutual Chemistry Sparks Engine.
 * Replaces external AI Wingman with pure data-driven profile comparison.
 * Zero external LLM cost, sub-1ms response time, 100% authentic user data.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MutualChemistrySparksEngine {

    /**
     * Calculates 3 contextual, authentic conversation sparks between two matched profiles.
     *
     * @param viewerProfile Profile of the user initiating the view
     * @param candidateProfile Profile of the matched candidate
     * @param quiz Current state of the 10-second rapid icebreaker quiz (if available)
     * @return List of 3 tailored conversation starters
     */
    public List<String> generateMutualSparks(Profile viewerProfile, Profile candidateProfile, MatchDto.IcebreakerQuizDto quiz) {
        return generatePersonalizedOpeners(viewerProfile, candidateProfile, quiz, List.of(), 3);
    }

    public List<String> generateDiscoveryOpeners(Profile viewerProfile, Profile candidateProfile, List<FriendVouch> vouches) {
        return generatePersonalizedOpeners(viewerProfile, candidateProfile, null, vouches != null ? vouches : List.of(), 4);
    }

    public List<String> generatePersonalizedOpeners(
            Profile viewerProfile,
            Profile candidateProfile,
            MatchDto.IcebreakerQuizDto quiz,
            List<FriendVouch> vouches,
            int maxCount) {
        List<String> sparks = new ArrayList<>();
        String candidateName = (candidateProfile != null && candidateProfile.getDisplayName() != null && !candidateProfile.getDisplayName().isBlank())
                ? candidateProfile.getDisplayName().trim()
                : "Match";

        if (candidateProfile == null) {
            return List.of(
                    "Hey " + candidateName + "! Chai person ya filter coffee team?",
                    "Weekend mein Nandi Hills sunrise ya Sunday brunch?",
                    "Quick test: Momos with spicy red chutney — yes or non-negotiable?"
            );
        }

        // 1. Icebreaker Quiz Agreement
        if (quiz != null && quiz.isCompleted()) {
            String quizSpark = generateQuizSpark(quiz, candidateName);
            if (quizSpark != null) sparks.add(quizSpark);
        }

        // 2. Friend Vouch Callback
        if (vouches != null && !vouches.isEmpty()) {
            FriendVouch top = vouches.get(0);
            sparks.add(String.format("Your friend %s vouched '%s' for you — ab yeh claim live test karna padega 😂",
                    top.getAuthorName(), top.getVouchTag()));
        }

        // 3. Voice Prompt Callback
        if (candidateProfile.getVoicePromptText() != null && !candidateProfile.getVoicePromptText().isBlank()) {
            String topic = candidateProfile.getVoicePromptText().trim();
            if (topic.length() > 48) topic = topic.substring(0, 45) + "...";
            sparks.add(String.format("Heard your voice note about \"%s\" — solid 10/10 storytelling %s!", topic, candidateName));
        }

        // 4. Verified Org / Alumni Badge Callback
        if (candidateProfile.getVerifiedOrgName() != null && !candidateProfile.getVerifiedOrgName().isBlank()) {
            if ("ALUMNI".equalsIgnoreCase(candidateProfile.getVerifiedOrgType())) {
                sparks.add(String.format("🎓 %s alumni! Campus canteen ki kaunsi dish abhi bhi miss hoti hai?", candidateProfile.getVerifiedOrgName()));
            } else {
                sparks.add(String.format("🏢 Verified @ %s! Post-work cutting chai unwind kahan hota hai?", candidateProfile.getVerifiedOrgName()));
            }
        }

        // 5. Shared Interests & Hobbies Overlap
        if (viewerProfile != null) {
            List<String> sharedInterests = findCommonInterests(viewerProfile, candidateProfile);
            if (!sharedInterests.isEmpty()) {
                sparks.add(createInterestSpark(sharedInterests.get(0), candidateName));
            }
        }

        // 6. Candidate Prompt Answer Highlight
        if (candidateProfile.getProfilePromptAnswer() != null && !candidateProfile.getProfilePromptAnswer().isBlank()) {
            String q = candidateProfile.getProfilePromptQuestion() != null ? candidateProfile.getProfilePromptQuestion() : "Your prompt";
            String ans = candidateProfile.getProfilePromptAnswer().trim();
            if (ans.length() > 55) ans = ans.substring(0, 52) + "...";
            sparks.add(String.format("Loved your answer to \"%s\" ('%s') — full story over coffee?", q, ans));
        }

        // 7. Meme DNA Callback
        if (candidateProfile.getSelectedMemeTitle() != null && !candidateProfile.getSelectedMemeTitle().isBlank()) {
            sparks.add(String.format("'%s' meme pasand hai? Certified green flag humor %s 🔥",
                    candidateProfile.getSelectedMemeTitle().trim(), candidateName));
        }

        // 8. Dietary & Lifestyle Match
        if (viewerProfile != null) {
            String lifestyleSpark = generateLifestyleSpark(viewerProfile, candidateProfile, candidateName);
            if (lifestyleSpark != null) sparks.add(lifestyleSpark);
        }

        // 9. City / Micro-Circle Local Hinglish Openers
        String city = candidateProfile.getCity() != null && !candidateProfile.getCity().isBlank()
                ? candidateProfile.getCity().trim()
                : (candidateProfile.getLocation() != null && !candidateProfile.getLocation().isBlank() ? candidateProfile.getLocation().trim() : "Bengaluru");
        String cityLower = city.toLowerCase();
        if (cityLower.contains("bengaluru") || cityLower.contains("bangalore")) {
            sparks.add("Rameshwaram ghee podi idli ya CTR masala dosa — Indiranagar/Malleshwaram pick batao ☕");
        } else if (cityLower.contains("mumbai")) {
            sparks.add("Bandra coffee walk ya Marine Drive sunset chai — Mumbai weekend plan kya rehta hai? 🌊");
        } else if (cityLower.contains("delhi") || cityLower.contains("gurgaon") || cityLower.contains("noida")) {
            sparks.add("CP ke chhole bhature ya Hauz Khas indie cafe — Delhi winter mein kaunsi team? 🥟");
        } else {
            sparks.add(String.format("Agar abhi %s mein cutting chai break lena ho, tumhara go-to adda kaunsa hai?", city));
        }

        sparks.add(String.format("Vibe check %s: spontaneous long drive playlist ya 2-hour deep cafe yap session?", candidateName));
        sparks.add(String.format("10/10 energy on your profile %s — what's one green flag your friends always mention?", candidateName));

        return sparks.stream().distinct().limit(Math.max(1, maxCount)).collect(Collectors.toList());
    }

    private String generateQuizSpark(MatchDto.IcebreakerQuizDto quiz, String candidateName) {
        if (quiz.isMutualAgreement()) {
            Integer ans = quiz.getUserAAnswer() != null ? quiz.getUserAAnswer() : quiz.getUserBAnswer();
            if (ans != null && quiz.getOptions() != null && ans >= 0 && ans < quiz.getOptions().size()) {
                String optionText = quiz.getOptions().get(ans);
                if (optionText.toLowerCase().contains("coffee") || optionText.toLowerCase().contains("dosa")) {
                    return "⚡ 100% agreement on the Sunday Dosa crawl! Rameshwaram or CTR butter masala dosa?";
                } else if (optionText.toLowerCase().contains("sleep") || optionText.toLowerCase().contains("podcast")) {
                    return "⚡ Both voted to sleep in & binge podcasts! What is your current show obsession?";
                } else if (optionText.toLowerCase().contains("road trip") || optionText.toLowerCase().contains("nandi")) {
                    return "⚡ Mutual road trip vibe! Who's taking the wheel and who's controlling aux?";
                }
                return String.format("⚡ 100%% agreement on '%s'! We're definitely on the exact same wavelength.", optionText);
            }
            return "⚡ Both of us picked the exact same answer! What are the odds?";
        } else if (quiz.getUserAAnswer() != null && quiz.getUserBAnswer() != null && quiz.getOptions() != null) {
            int a = quiz.getUserAAnswer();
            int b = quiz.getUserBAnswer();
            if (a >= 0 && a < quiz.getOptions().size() && b >= 0 && b < quiz.getOptions().size()) {
                return String.format("⚡ Sunday debate time! You voted for '%s' — think you can convince me?", quiz.getOptions().get(b));
            }
        }
        return null;
    }

    public List<String> findCommonInterests(Profile a, Profile b) {
        Set<String> setA = extractNormalizedTags(a);
        Set<String> setB = extractNormalizedTags(b);

        List<String> common = new ArrayList<>();
        for (String tagA : setA) {
            for (String tagB : setB) {
                if (tagA.equalsIgnoreCase(tagB) || tagA.contains(tagB) || tagB.contains(tagA)) {
                    common.add(tagA);
                    break;
                }
            }
        }
        return common;
    }

    private Set<String> extractNormalizedTags(Profile p) {
        Set<String> tags = new LinkedHashSet<>();
        if (p == null) return tags;

        if (p.getInterests() != null && !p.getInterests().isBlank()) {
            for (String item : p.getInterests().split(",")) {
                String cleaned = cleanTag(item);
                if (!cleaned.isBlank()) tags.add(cleaned);
            }
        }
        if (p.getHobbies() != null && !p.getHobbies().isBlank()) {
            for (String item : p.getHobbies().split(",")) {
                String cleaned = cleanTag(item);
                if (!cleaned.isBlank()) tags.add(cleaned);
            }
        }
        return tags;
    }

    private String cleanTag(String raw) {
        if (raw == null) return "";
        return raw.replaceAll("[^a-zA-Z0-9 &]", "").trim();
    }

    private String createInterestSpark(String interest, String candidateName) {
        String lower = interest.toLowerCase();
        if (lower.contains("coffee") || lower.contains("cafe")) {
            return "☕ You both love specialty coffee! What's your go-to roastery or cafe in town?";
        }
        if (lower.contains("cycling") || lower.contains("cycle") || lower.contains("bike")) {
            return "🚴 Fellow cyclists! Have you done an early morning weekend ride to Cubbon or Nandi?";
        }
        if (lower.contains("trek") || lower.contains("hiking") || lower.contains("hike")) {
            return "🥾 Both into trekking & outdoors! What's the best trail or summit you've explored?";
        }
        if (lower.contains("read") || lower.contains("book")) {
            return "📚 Fellow book lovers! What's one book you find yourself recommending to everyone?";
        }
        if (lower.contains("stand") || lower.contains("comedy")) {
            return "🎙️ Both into stand-up comedy! Who's your favorite comedian you've watched live?";
        }
        if (lower.contains("gym") || lower.contains("fitness") || lower.contains("workout")) {
            return "🏋️ Both prioritize fitness! Morning workout warrior or evening gym crew?";
        }
        if (lower.contains("yoga") || lower.contains("meditation")) {
            return "🧘 Shared mindfulness vibe! Do you practice daily or as a weekend reset?";
        }
        if (lower.contains("cook") || lower.contains("baking") || lower.contains("bake")) {
            return "🍳 Both enjoy cooking! What's your signature dish you'd make for a dinner date?";
        }
        if (lower.contains("art") || lower.contains("paint") || lower.contains("photo")) {
            return "🎨 Creative minds! What kind of visual art or photography inspires you the most?";
        }
        if (lower.contains("gaming") || lower.contains("game")) {
            return "🎮 Gamers at heart! PC, console, or intense board games on game night?";
        }
        if (lower.contains("music") || lower.contains("spotify") || lower.contains("production")) {
            return "🎧 Shared music taste! Which artist or indie album do you have on repeat lately?";
        }
        return String.format("🎯 You both share an interest in %s! What got you started with that?", interest);
    }

    private String generateLifestyleSpark(Profile a, Profile b, String candidateName) {
        // Dietary match
        if (a.getDietaryPref() != null && b.getDietaryPref() != null) {
            if ((a.getDietaryPref() == DietaryPreference.PURE_VEG || a.getDietaryPref() == DietaryPreference.STRICT_JAIN || a.getDietaryPref() == DietaryPreference.VEGAN) &&
                (b.getDietaryPref() == DietaryPreference.PURE_VEG || b.getDietaryPref() == DietaryPreference.STRICT_JAIN || b.getDietaryPref() == DietaryPreference.VEGAN)) {
                return "🥗 100% Veggie match! Up for finding the best butter masala dosa & chaat spots in town?";
            }
            if (a.getDietaryPref() == DietaryPreference.NON_VEG && b.getDietaryPref() == DietaryPreference.NON_VEG) {
                return "🍗 Fellow non-veg foodies! What is your undisputed top biryani spot in the city?";
            }
            if (a.getDietaryPref() == DietaryPreference.EGGETARIAN && b.getDietaryPref() == DietaryPreference.EGGETARIAN) {
                return "🍳 Eggetarian twins! Sourdough avocado-egg toast or late-night street rolls?";
            }
        }

        // Living situation
        if (a.getLivingStatus() != null && b.getLivingStatus() != null &&
            a.getLivingStatus() == LivingStatus.INDEPENDENT_FLAT && b.getLivingStatus() == LivingStatus.INDEPENDENT_FLAT) {
            return "🏠 Both enjoying independent flat life! What's your #1 house rule?";
        }

        // Vacation vibe
        if (a.getVacationPreference() != null && b.getVacationPreference() != null &&
            !a.getVacationPreference().isBlank() && a.getVacationPreference().equalsIgnoreCase(b.getVacationPreference())) {
            String vac = a.getVacationPreference();
            if (vac.toLowerCase().contains("beach")) {
                return "🏖️ Shared beach vacation vibe! Relaxing South Goa shack or scuba in the Andamans?";
            }
            if (vac.toLowerCase().contains("trek") || vac.toLowerCase().contains("mountain")) {
                return "🏔️ Mountains over beaches! Road trip up Western Ghats or Himachal expedition?";
            }
            return String.format("✈️ Both love '%s' vacations! Where's your next dream getaway?", vac);
        }

        // Drinking habit
        if (a.getDrinkingHabit() != null && b.getDrinkingHabit() != null &&
            a.getDrinkingHabit().toLowerCase().contains("non-drinker") && b.getDrinkingHabit().toLowerCase().contains("non-drinker")) {
            return "☕ Both prefer to skip alcohol! Artisanal boba or late-night hot chocolate date?";
        }

        return null;
    }
}
