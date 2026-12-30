package com.match.SwipeAI;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.match.SwipeAI.dto.RecommendationDto;
import com.match.SwipeAI.enums.*;
import com.match.SwipeAI.model.DesireProfile;
import com.match.SwipeAI.model.Interaction;
import com.match.SwipeAI.model.Profile;
import com.match.SwipeAI.model.User;
import com.match.SwipeAI.repository.DesireProfileRepository;
import com.match.SwipeAI.repository.InteractionRepository;
import com.match.SwipeAI.repository.ProfileRepository;
import com.match.SwipeAI.repository.UserRepository;
import com.match.SwipeAI.security.JwtAuthFilter;
import com.match.SwipeAI.security.JwtUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import com.match.SwipeAI.service.integration.PushNotificationService;
import com.match.SwipeAI.websocket.ChatWebSocketHandler;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:swipe_rec_test;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "JWT_SECRET=super_secret_test_key_minimum_32_bytes_long_swipeai_2026!",
        "SERVER_PEPPER=test_pepper_key_2026"
})
class RecommendationEngineIntegrationTests {

    @Autowired private WebApplicationContext webApplicationContext;
    @Autowired private UserRepository userRepository;
    @Autowired private ProfileRepository profileRepository;
    @Autowired private DesireProfileRepository desireProfileRepository;
    @Autowired private InteractionRepository interactionRepository;
    @Autowired private JwtAuthFilter jwtAuthFilter;
    @Autowired private JwtUtil jwtUtil;

    @MockitoBean private PushNotificationService pushNotificationService;
    @MockitoBean private ChatWebSocketHandler chatWebSocketHandler;

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    private User viewer;
    private UUID topCandidateId;
    private UUID careerCandidateId;
    private UUID lowMatchCandidateId;

    @BeforeEach
    void setup() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .addFilter(jwtAuthFilter)
                .build();

        interactionRepository.deleteAll();
        desireProfileRepository.deleteAll();
        profileRepository.deleteAll();
        userRepository.deleteAll();

        viewer = userRepository.save(User.builder()
                .phoneE164("+919800000001")
                .gender(Gender.MALE)
                .birthDate(LocalDate.now().minusYears(28))
                .intent(DatingIntent.SERIOUS_DATING)
                .latitude(12.9716)
                .longitude(77.5946)
                .faceVerified(true)
                .digilockerVerified(true)
                .karmaScore(185)
                .build());

        profileRepository.save(Profile.builder()
                .userId(viewer.getId())
                .displayName("Aarav")
                .genderDisplay("Man")
                .genderPreferenceDisplay("Women")
                .dietaryPref(DietaryPreference.PURE_VEG)
                .interests("Specialty Coffee, Jazz, Running, Product Design")
                .hobbies("Trekking, Pour-over Brewing")
                .relationshipIntent("SERIOUS_DATING")
                .city("Bengaluru")
                .neighborhood("Indiranagar")
                .microCircle("Indiranagar Espresso & Books")
                .sunSign("Leo")
                .languagesSpoken(List.of("English", "Hindi"))
                .build());

        desireProfileRepository.save(DesireProfile.builder()
                .userId(viewer.getId())
                .isConfigured(true)
                .minAge(24)
                .maxAge(31)
                .maxDistanceKm(20)
                .dietaryHarmony("VEG_SPECTRUM")
                .smokingComfort("NON_SMOKER_PREFERRED")
                .drinkingComfort("NO_PREFERENCE")
                .relationshipIntentMatch("SERIOUS_DATING")
                .weekendVibe("MOUNTAIN_TREKS")
                .greenFlags(List.of("Specialty Coffee", "Reads physical books"))
                .preferredProfessions(List.of("Architect", "Product Designer"))
                .naturalLanguagePrompt("coffee books trekking")
                .build());

        // Candidate 1: Ideal all-round alignment
        User topCand = createCandidate("Ananya", "+919800000002", 26, Gender.FEMALE, "Woman", "Men",
                12.9784, 77.6408, DietaryPreference.PURE_VEG, "Never", "Occasional",
                "SERIOUS_DATING", "Specialty Coffee, Jazz, Running", "Reads physical books every Sunday",
                "Product Designer", "Figma", "MOUNTAIN", "Indiranagar Espresso & Books", "Sagittarius");
        topCandidateId = topCand.getId();

        // Candidate 2: Lower interest overlap, exact preferred profession ("Principal Architect")
        User careerCand = createCandidate("Meera", "+919800000003", 27, Gender.FEMALE, "Woman", "Men",
                12.9352, 77.6245, DietaryPreference.EGGETARIAN, "Never", "Never",
                "CASUAL", "Pottery, Painting", "Design nerd & urban studio",
                "Principal Architect", "Studio Craft", "BEACH", "Koramangala Art", "Virgo");
        careerCandidateId = careerCand.getId();

        // Candidate 3: Weak match (far, older than window, mismatched diet & smoking, casual)
        User lowCand = createCandidate("Rhea", "+919800000004", 36, Gender.FEMALE, "Woman", "Men",
                19.0760, 72.8777, DietaryPreference.NON_VEG, "Regularly", "Frequently",
                "CASUAL", "Nightlife, Clubbing", "Mumbai party scenes",
                "Sales Lead", "Metro Corp", "BEACH", "Bandra Nightlife", "Scorpio");
        lowMatchCandidateId = lowCand.getId();

        // Incognito user should never appear
        User hidden = createCandidate("Hidden", "+919800000005", 26, Gender.FEMALE, "Woman", "Men",
                12.9716, 77.5946, DietaryPreference.PURE_VEG, "Never", "Never",
                "SERIOUS_DATING", "Specialty Coffee, Jazz", "Secret",
                "Product Designer", "Stealth", "MOUNTAIN", "Indiranagar", "Leo");
        hidden.setIsIncognito(true);
        userRepository.save(hidden);
    }

    private User createCandidate(
            String name, String phoneE164, int age, Gender gender, String genderDisplay, String genderPref,
            double lat, double lon, DietaryPreference diet, String smoke, String drink,
            String intent, String interests, String bio, String occupation, String company,
            String vacation, String microCircle, String sunSign) {
        User u = userRepository.save(User.builder()
                .phoneE164(phoneE164)
                .gender(gender)
                .birthDate(LocalDate.now().minusYears(age))
                .intent(DatingIntent.valueOf(intent.equals("CASUAL") ? "CASUAL_DATES" : "SERIOUS_DATING"))
                .latitude(lat)
                .longitude(lon)
                .faceVerified(true)
                .digilockerVerified(true)
                .karmaScore(190)
                .build());
        profileRepository.save(Profile.builder()
                .userId(u.getId())
                .displayName(name)
                .genderDisplay(genderDisplay)
                .genderPreferenceDisplay(genderPref)
                .dietaryPref(diet)
                .smokingHabit(smoke)
                .drinkingHabit(drink)
                .relationshipIntent(intent)
                .interests(interests)
                .hobbies("Morning runs")
                .bio(bio)
                .occupation(occupation)
                .job(occupation)
                .company(company)
                .vacationPreference(vacation)
                .city("Bengaluru")
                .neighborhood("Indiranagar")
                .microCircle(microCircle)
                .sunSign(sunSign)
                .languagesSpoken(List.of("English", "Hindi"))
                .build());
        return u;
    }

    @Test
    @DisplayName("GET /v1/discovery/recommendations returns ranked profiles with 6-axis percentages")
    void testGetRankedRecommendations() throws Exception {
        String token = jwtUtil.generateToken(viewer.getId(), viewer.getPhoneE164());

        MvcResult result = mockMvc.perform(get("/v1/discovery/recommendations")
                        .header("Authorization", "Bearer " + token)
                        .param("limit", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("success"))
                .andExpect(jsonPath("$.analysis.hasConfiguredDesire").value(true))
                .andExpect(jsonPath("$.analysis.totalCandidatesEvaluated").value(greaterThanOrEqualTo(3)))
                .andExpect(jsonPath("$.recommendations", hasSize(greaterThanOrEqualTo(3))))
                .andExpect(jsonPath("$.recommendations[0].userId").value(topCandidateId.toString()))
                .andExpect(jsonPath("$.recommendations[0].rank").value(1))
                .andExpect(jsonPath("$.recommendations[0].recommendationPercent").value(greaterThanOrEqualTo(85)))
                .andExpect(jsonPath("$.recommendations[0].dimensionBreakdown", hasSize(6)))
                .andExpect(jsonPath("$.recommendations[0].matchReasons", not(empty())))
                .andReturn();

        RecommendationDto.RecommendationsResponse body = objectMapper.readValue(
                result.getResponse().getContentAsString(), RecommendationDto.RecommendationsResponse.class);

        int topPct = body.getRecommendations().get(0).getRecommendationPercent();
        int lastPct = body.getRecommendations().get(body.getRecommendations().size() - 1).getRecommendationPercent();
        assertTrue(topPct > lastPct, "Highest-match recommendation must strictly outrank lowest-match candidate");
        assertEquals(lowMatchCandidateId, body.getRecommendations().get(body.getRecommendations().size() - 1).getUserId());
    }

    @Test
    @DisplayName("POST /v1/discovery/recommendations honors custom priority weights & learned swipe affinity")
    void testCustomWeightsAndLearnedAffinity() throws Exception {
        // Record a prior LIKE on a profile with Jazz & PURE_VEG so learned affinity activates
        User likedEarlier = createCandidate("Tara", "+919800000006", 25, Gender.FEMALE, "Woman", "Men",
                12.9716, 77.5946, DietaryPreference.PURE_VEG, "Never", "Never",
                "SERIOUS_DATING", "Jazz, Specialty Coffee", "Loves books",
                "Founder", "BlunderR", "MOUNTAIN", "Indiranagar", "Leo");
        interactionRepository.save(Interaction.builder()
                .actorId(viewer.getId())
                .targetId(likedEarlier.getId())
                .actionType(ActionType.LIKE)
                .build());

        String token = jwtUtil.generateToken(viewer.getId(), viewer.getPhoneE164());
        RecommendationDto.RecommendationRequest req = RecommendationDto.RecommendationRequest.builder()
                .limit(10)
                .minMatchPercent(65)
                .includeLearnedAffinity(true)
                .weights(RecommendationDto.RecommendationWeights.builder()
                        .interests(25)
                        .lifestyle(20)
                        .intent(20)
                        .career(15)
                        .proximity(12)
                        .trustCosmic(8)
                        .build())
                .build();

        MvcResult result = mockMvc.perform(post("/v1/discovery/recommendations")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.pastLikesAnalyzed").value(1))
                .andExpect(jsonPath("$.analysis.learnedAffinityTraits", hasItem("jazz")))
                .andExpect(jsonPath("$.recommendations[0].userId").value(topCandidateId.toString()))
                .andExpect(jsonPath("$.recommendations[0].learnedAffinityDelta").value(greaterThan(0)))
                .andReturn();

        RecommendationDto.RecommendationsResponse body = objectMapper.readValue(
                result.getResponse().getContentAsString(), RecommendationDto.RecommendationsResponse.class);
        // Verify minMatchPercent=65 excluded Rhea or kept only >= 65
        assertTrue(body.getRecommendations().stream().allMatch(r -> r.getRecommendationPercent() >= 65));
        assertNotNull(careerCandidateId);
    }

    @Test
    @DisplayName("GET /v1/discovery/recommendations works from existing Profile alone when DesireProfile is absent")
    void testProfileOnlyExistingUserWithoutDesireProfile() throws Exception {
        User vikram = userRepository.save(User.builder()
                .phoneE164("+919800000010")
                .gender(Gender.MALE)
                .birthDate(LocalDate.now().minusYears(34))
                .intent(DatingIntent.MARRIAGE_MINDED)
                .latitude(19.0760)
                .longitude(72.8777)
                .faceVerified(true)
                .digilockerVerified(true)
                .karmaScore(180)
                .build());

        profileRepository.save(Profile.builder()
                .userId(vikram.getId())
                .displayName("Vikram")
                .genderDisplay("Man")
                .genderPreferenceDisplay("Women")
                .dietaryPref(DietaryPreference.PURE_VEG)
                .smokingHabit("Never")
                .drinkingHabit("Never")
                .vacationPreference("MOUNTAIN")
                .occupation("Software Architect")
                .job("Software Architect")
                .education("Masters")
                .relationshipIntent("MARRIAGE_MINDED")
                .interests("Trekking, Classical Music, Coffee")
                .bio("Calm marathoner who loves Sahyadri treks and filter coffee")
                .city("Mumbai")
                .neighborhood("Bandra")
                .sunSign("Taurus")
                .languagesSpoken(List.of("English", "Hindi"))
                .build());

        // Candidate matching Vikram's own profile (without any DesireProfile configured!)
        User bestForVikram = createCandidate("Shruti", "+919800000011", 32, Gender.FEMALE, "Woman", "Men",
                19.0600, 72.8362, DietaryPreference.PURE_VEG, "Never", "Never",
                "MARRIAGE_MINDED", "Trekking, Classical Music, Coffee",
                "Sahyadri mountain treks and calm Sunday mornings",
                "Cloud Architect", "TechCorp", "MOUNTAIN", "Bandra Runners", "Virgo");

        String token = jwtUtil.generateToken(vikram.getId(), vikram.getPhoneE164());

        MvcResult result = mockMvc.perform(get("/v1/discovery/recommendations")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.hasConfiguredDesire").value(false))
                .andExpect(jsonPath("$.analysis.preferenceSource").value("Auto-Analyzed from Your Profile"))
                .andExpect(jsonPath("$.analysis.viewerAge").value(34))
                .andExpect(jsonPath("$.analysis.preferredMinAge").value(28))
                .andExpect(jsonPath("$.analysis.preferredMaxAge").value(38))
                .andExpect(jsonPath("$.analysis.preferredDiet").value("PURE_VEG"))
                .andExpect(jsonPath("$.recommendations[0].userId").value(bestForVikram.getId().toString()))
                .andExpect(jsonPath("$.recommendations[0].recommendationPercent").value(greaterThanOrEqualTo(85)))
                .andReturn();

        RecommendationDto.RecommendationsResponse resp = objectMapper.readValue(
                result.getResponse().getContentAsString(), RecommendationDto.RecommendationsResponse.class);
        assertFalse(resp.getRecommendations().isEmpty());
        assertNotNull(resp.getAnalysis().getDerivedSummary());
        assertTrue(resp.getAnalysis().getDerivedSummary().contains("Profile age 34"));
    }

    @Test
    @DisplayName("POST /v1/discovery/feed internally ranks highest profile-based recommendation first without extra UI endpoints")
    void testInternalDiscoveryFeedRanksBestProfileFirst() throws Exception {
        // Profile-only viewer (no DesireProfile configured)
        User dev = userRepository.save(User.builder()
                .phoneE164("+919800000020")
                .gender(Gender.MALE)
                .birthDate(LocalDate.now().minusYears(29))
                .intent(DatingIntent.SERIOUS_DATING)
                .latitude(12.9716)
                .longitude(77.5946)
                .faceVerified(true)
                .digilockerVerified(true)
                .karmaScore(185)
                .build());
        profileRepository.save(Profile.builder()
                .userId(dev.getId())
                .displayName("Dev")
                .genderDisplay("Man")
                .genderPreferenceDisplay("Women")
                .dietaryPref(DietaryPreference.PURE_VEG)
                .smokingHabit("Never")
                .drinkingHabit("Never")
                .vacationPreference("MOUNTAIN")
                .occupation("Product Manager")
                .job("Product Manager")
                .relationshipIntent("SERIOUS_DATING")
                .interests("Specialty Coffee, Trekking, Jazz")
                .bio("Filter coffee & weekend Coorg treks")
                .city("Bengaluru")
                .neighborhood("Indiranagar")
                .microCircle("Koramangala Tech")
                .sunSign("Leo")
                .languagesSpoken(List.of("English", "Hindi"))
                .build());

        // Candidate A: Closer (1.2 km) but weaker fit (non-veg, smoker, casual, mismatched interests)
        User weakerCloser = createCandidate("Zoya", "+919800000021", 29, Gender.FEMALE, "Woman", "Men",
                12.9750, 77.6000, DietaryPreference.NON_VEG, "Regularly", "Frequently",
                "CASUAL", "Nightlife, Clubbing", "Late night gigs",
                "Sales", "Corp", "BEACH", "Indiranagar Nightlife", "Scorpio");

        // Candidate B: Slightly further within city (5.5 km) but ideal profile match
        User bestMatch = createCandidate("Sana", "+919800000022", 28, Gender.FEMALE, "Woman", "Men",
                12.9352, 77.6245, DietaryPreference.PURE_VEG, "Never", "Never",
                "SERIOUS_DATING", "Specialty Coffee, Trekking, Jazz", "Loves Coorg mountain treks and coffee",
                "Product Manager", "TechCo", "MOUNTAIN", "HSR Circle", "Sagittarius");

        String token = jwtUtil.generateToken(dev.getId(), dev.getPhoneE164());

        mockMvc.perform(post("/v1/discovery/feed")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"latitude\":12.9716,\"longitude\":77.5946,\"maxDistanceKm\":30,\"limit\":10}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("success"))
                .andExpect(jsonPath("$.data.candidates[0].userId").value(bestMatch.getId().toString()))
                .andExpect(jsonPath("$.data.candidates[0].compatibilityScore").value(greaterThanOrEqualTo(80)))
                .andExpect(jsonPath("$.data.candidates[0].desireMatchPercent").doesNotExist())
                .andExpect(jsonPath("$.data.candidates[?(@.userId == '" + weakerCloser.getId() + "')]", hasSize(1)));
    }
}
