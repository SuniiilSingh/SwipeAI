package com.match.SwipeAI;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.match.SwipeAI.dto.CallingDto;
import com.match.SwipeAI.dto.DiscoveryDto;
import com.match.SwipeAI.dto.PaymentDto;
import com.match.SwipeAI.dto.SafeDateDto;
import com.match.SwipeAI.enums.*;
import com.match.SwipeAI.model.*;
import com.match.SwipeAI.repository.*;
import com.match.SwipeAI.security.JwtAuthFilter;
import com.match.SwipeAI.security.JwtUtil;
import com.match.SwipeAI.service.EmailAuthService;
import com.match.SwipeAI.service.NotificationSchedulerService;
import com.match.SwipeAI.service.ProfileService;
import org.springframework.test.util.ReflectionTestUtils;
import com.match.SwipeAI.service.integration.PushNotificationService;
import com.match.SwipeAI.service.integration.UpiPaymentService;
import com.match.SwipeAI.websocket.ChatWebSocketHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:swipe_wave2_test;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "JWT_SECRET=super_secret_test_key_minimum_32_bytes_long_swipeai_2026!",
        "SERVER_PEPPER=test_pepper_key_2026",
        "app.features.digilocker.enabled=true",
        "app.features.twilio.enabled=false"
})
class FeaturesWave2IntegrationTests {

    @Autowired private WebApplicationContext webApplicationContext;
    @Autowired private UserRepository userRepository;
    @Autowired private ProfileRepository profileRepository;
    @Autowired private MatchRepository matchRepository;
    @Autowired private InteractionRepository interactionRepository;
    @Autowired private ChatMessageRepository chatMessageRepository;
    @Autowired private SafeDateSpotRepository safeDateSpotRepository;
    @Autowired private SafeDateSessionRepository safeDateSessionRepository;
    @Autowired private VirtualChaiCallRepository virtualChaiCallRepository;
    @Autowired private FriendVouchRepository friendVouchRepository;
    @Autowired private UserContactShieldRepository shieldRepository;
    @Autowired private UpiOrderRepository upiOrderRepository;
    @Autowired private PaymentAuditLogRepository paymentAuditLogRepository;
    @Autowired private PaymentExecutionLogRepository paymentExecutionLogRepository;
    @Autowired private JwtAuthFilter jwtAuthFilter;
    @Autowired private JwtUtil jwtUtil;
    @Autowired private EmailAuthService emailAuthService;
    @Autowired private NotificationSchedulerService notificationSchedulerService;
    @Autowired private UpiPaymentService upiPaymentService;
    @Autowired private ProfileService profileService;

    @MockitoBean
    private PushNotificationService pushNotificationService;

    @MockitoBean
    private ChatWebSocketHandler chatWebSocketHandler;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private MockMvc mockMvc;

    private User userA;
    private Profile profileA;
    private String tokenA;

    private User userB;
    private Profile profileB;
    private String tokenB;

    private SafeDateSpot safeSpot;

    @BeforeEach
    void setup() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .addFilter(jwtAuthFilter)
                .build();

        virtualChaiCallRepository.deleteAll();
        friendVouchRepository.deleteAll();
        safeDateSessionRepository.deleteAll();
        safeDateSpotRepository.deleteAll();
        interactionRepository.deleteAll();
        chatMessageRepository.deleteAll();
        matchRepository.deleteAll();
        shieldRepository.deleteAll();
        paymentExecutionLogRepository.deleteAll();
        paymentAuditLogRepository.deleteAll();
        upiOrderRepository.deleteAll();
        profileRepository.deleteAll();
        userRepository.deleteAll();

        userA = userRepository.save(User.builder()
                .phoneE164("+919811100001")
                .gender(Gender.MALE)
                .intent(DatingIntent.SERIOUS_DATING)
                .birthDate(LocalDate.of(1998, 4, 12))
                .digilockerVerified(true)
                .whatsappVerified(true)
                .faceVerified(true)
                .livenessScore(0.96)
                .karmaScore(100)
                .sparksBalance(2)
                .boostsBalance(1)
                .rewindsBalance(1)
                .likePeeksBalance(1)
                .hasActivePass(false)
                .build());

        profileA = profileRepository.save(Profile.builder()
                .userId(userA.getId())
                .displayName("Aarav")
                .genderDisplay("Man")
                .city("Bengaluru")
                .photo1("https://cdn.blunderr.in/aarav1.jpg")
                .verificationStatus("VERIFIED")
                .build());

        tokenA = jwtUtil.generateToken(userA.getId(), userA.getPhoneE164());

        userB = userRepository.save(User.builder()
                .phoneE164("+919811100002")
                .gender(Gender.FEMALE)
                .intent(DatingIntent.SERIOUS_DATING)
                .birthDate(LocalDate.of(1999, 8, 22))
                .digilockerVerified(true)
                .whatsappVerified(true)
                .faceVerified(true)
                .livenessScore(0.95)
                .karmaScore(100)
                .sparksBalance(2)
                .boostsBalance(0)
                .rewindsBalance(1)
                .likePeeksBalance(0)
                .hasActivePass(false)
                .build());

        profileB = profileRepository.save(Profile.builder()
                .userId(userB.getId())
                .displayName("Ananya")
                .genderDisplay("Woman")
                .city("Bengaluru")
                .photo1("https://cdn.blunderr.in/ananya1.jpg")
                .voicePromptUrl("https://media.blunderr.in/ananya_intro.m4a")
                .voicePromptDuration(14)
                .voicePromptText("Guess my favorite filter coffee spot in Indiranagar!")
                .verificationStatus("VERIFIED")
                .build());

        tokenB = jwtUtil.generateToken(userB.getId(), userB.getPhoneE164());

        safeSpot = safeDateSpotRepository.save(SafeDateSpot.builder()
                .name("Blue Tokai Coffee Roasters")
                .brand("Blue Tokai")
                .address("100 Feet Rd, Indiranagar, Bengaluru")
                .city("Bengaluru")
                .neighborhood("Indiranagar")
                .latitude(12.9784)
                .longitude(77.6408)
                .discountPercent(15)
                .couponCode("BLUNDERR15")
                .sosEnabled(true)
                .build());
    }

    @Test
    @DisplayName("#3 Paid Virtual Chai (Option A VIP + Option B Call Packs): gates unpaid, bills once on accept, 0 charge on decline")
    void testPaidVirtualChaiGateAndBilling() throws Exception {
        Match match = matchRepository.save(Match.builder()
                .userAId(userA.getId())
                .userBId(userB.getId())
                .initiatorId(userA.getId())
                .status(MatchStatus.ACTIVE_CHAT)
                .expiresAt(OffsetDateTime.now().plusHours(40))
                .build());

        // 1. Unpaid userA (no pass, 0 call credits) gets 402 CALL_PURCHASE_REQUIRED
        CallingDto.VirtualChaiSessionRequest audioReq = new CallingDto.VirtualChaiSessionRequest(match.getId(), false);
        mockMvc.perform(post("/v1/calling/virtual-chai/session")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(audioReq)))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.code").value("CALL_PURCHASE_REQUIRED"));

        // 2. Grant Option B CALL_AUDIO_PACK_39 (+5 audio credits) & dial audio call
        upiPaymentService.grantUserBenefits(userA.getId(), SkuType.CALL_AUDIO_PACK_39);
        assertEquals(5, userRepository.findById(userA.getId()).orElseThrow().getAudioCallCredits());

        mockMvc.perform(post("/v1/calling/virtual-chai/session")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(audioReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roomName").isNotEmpty())
                .andExpect(jsonPath("$.participantToken").isNotEmpty());

        // Recipient declines -> 0 credits charged (stays 5)
        CallingDto.CallSignalRequest declineReq = new CallingDto.CallSignalRequest();
        declineReq.setMatchId(match.getId());
        declineReq.setSignalType("CALL_DECLINED");
        mockMvc.perform(post("/v1/calling/virtual-chai/signal")
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(declineReq)))
                .andExpect(status().isOk());
        assertEquals(5, userRepository.findById(userA.getId()).orElseThrow().getAudioCallCredits());

        // 3. Redial & recipient (free userB!) accepts -> 1 audio credit charged once (5 -> 4)
        mockMvc.perform(post("/v1/calling/virtual-chai/session")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(audioReq)))
                .andExpect(status().isOk());

        CallingDto.CallSignalRequest acceptReq = new CallingDto.CallSignalRequest();
        acceptReq.setMatchId(match.getId());
        acceptReq.setSignalType("CALL_ACCEPTED");
        mockMvc.perform(post("/v1/calling/virtual-chai/signal")
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(acceptReq)))
                .andExpect(status().isOk());
        assertEquals(4, userRepository.findById(userA.getId()).orElseThrow().getAudioCallCredits());

        // 4. Video call still blocked (0 video credits), until CALL_VIDEO_PACK_79 (+3) or VIP Pass (Option A)
        CallingDto.VirtualChaiSessionRequest videoReq = new CallingDto.VirtualChaiSessionRequest(match.getId(), true);
        mockMvc.perform(post("/v1/calling/virtual-chai/session")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(videoReq)))
                .andExpect(status().isPaymentRequired());

        upiPaymentService.grantUserBenefits(userA.getId(), SkuType.CALL_VIDEO_PACK_79);
        mockMvc.perform(post("/v1/calling/virtual-chai/session")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(videoReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.video").value(true));

        // Accept deducts 1 video credit (3 -> 2)
        mockMvc.perform(post("/v1/calling/virtual-chai/signal")
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(acceptReq)))
                .andExpect(status().isOk());
        assertEquals(2, userRepository.findById(userA.getId()).orElseThrow().getVideoCallCredits());

        // 5. Option A: VIP Pass holder (userB with WEEKEND_PASS_79) calls video with 0 pack credits deducted
        upiPaymentService.grantUserBenefits(userB.getId(), SkuType.WEEKEND_PASS_79);
        mockMvc.perform(post("/v1/calling/virtual-chai/session")
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(videoReq)))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("#3 Virtual Chai: CALL_VOICE_CLIP signal relays audioUrl and durationSec over WebSocket")
    void testVirtualChaiVoiceClipSignalRelay() throws Exception {
        Match match = matchRepository.save(Match.builder()
                .userAId(userA.getId())
                .userBId(userB.getId())
                .initiatorId(userA.getId())
                .status(MatchStatus.ACTIVE_CHAT)
                .expiresAt(OffsetDateTime.now().plusHours(40))
                .build());

        CallingDto.CallSignalRequest req = new CallingDto.CallSignalRequest();
        req.setMatchId(match.getId());
        req.setSignalType("CALL_VOICE_CLIP");
        req.setAudioUrl("https://media.blunderr.in/chai_clip_01.m4a");
        req.setDurationSec(6);

        mockMvc.perform(post("/v1/calling/virtual-chai/signal")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELIVERED"))
                .andExpect(jsonPath("$.signal").value("CALL_VOICE_CLIP"));

        verify(chatWebSocketHandler, times(1)).sendMessageToUser(
                eq(userB.getId().toString()),
                argThat((Object payload) -> {
                    if (!(payload instanceof Map<?, ?> m)) return false;
                    return "CALL_VOICE_CLIP".equals(m.get("type"))
                            && "https://media.blunderr.in/chai_clip_01.m4a".equals(m.get("audioUrl"))
                            && Integer.valueOf(6).equals(m.get("durationSec"))
                            && userA.getId().toString().equals(m.get("senderId"));
                })
        );
    }

    @Test
    @DisplayName("#5 Blind Voice Speed-Dating: returns masked voice deck and reveals name & portrait on mutual LIKE")
    void testBlindVoiceSpeedDatingDeckAndMutualReveal() throws Exception {
        // 1. User A fetches voice speed-date deck -> User B is masked as "A***"
        mockMvc.perform(get("/v1/discovery/voice-speed-date")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].userId").value(userB.getId().toString()))
                .andExpect(jsonPath("$[0].maskedName").value("A***"))
                .andExpect(jsonPath("$[0].voicePromptUrl").value("https://media.blunderr.in/ananya_intro.m4a"));

        // 2. User B likes User A beforehand so User A's LIKE becomes a mutual match
        interactionRepository.save(Interaction.builder()
                .actorId(userB.getId())
                .targetId(userA.getId())
                .actionType(ActionType.LIKE)
                .contextType(ContextType.VOICE)
                .build());

        DiscoveryDto.InteractionRequest respondReq = new DiscoveryDto.InteractionRequest();
        respondReq.setTargetId(userB.getId());
        respondReq.setActionType(ActionType.LIKE);
        respondReq.setContextType(ContextType.VOICE);

        mockMvc.perform(post("/v1/discovery/voice-speed-date/respond")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(respondReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isMatch").value(true))
                .andExpect(jsonPath("$.matchId").isNotEmpty())
                .andExpect(jsonPath("$.revealedName").value("Ananya"))
                .andExpect(jsonPath("$.revealedPhoto").value("https://cdn.blunderr.in/ananya1.jpg"));
    }

    @Test
    @DisplayName("#7 Automated Push Re-Engagement: pushes only to faceVerified users and throttles >= 24h")
    void testScheduledReengagementPushAndThrottle() {
        User unverified = userRepository.save(User.builder()
                .phoneE164("+919811100099")
                .gender(Gender.FEMALE)
                .intent(DatingIntent.CASUAL_DATES)
                .faceVerified(false)
                .build());

        // First run dispatches to userA & userB, skips unverified
        notificationSchedulerService.sendEveningReengagementPushes();

        verify(pushNotificationService, times(1)).sendPushToUser(
                eq(userA.getId()), anyString(), anyString(), anyMap()
        );
        verify(pushNotificationService, times(1)).sendPushToUser(
                eq(userB.getId()), anyString(), anyString(), anyMap()
        );
        verify(pushNotificationService, never()).sendPushToUser(
                eq(unverified.getId()), anyString(), anyString(), anyMap()
        );

        assertNotNull(userRepository.findById(userA.getId()).orElseThrow().getLastReengagementPushAt());

        // Second immediate run should throttle both userA & userB (< 24h)
        reset(pushNotificationService);
        notificationSchedulerService.sendEveningReengagementPushes();
        verify(pushNotificationService, never()).sendPushToUser(any(), anyString(), anyString(), anyMap());
    }

    @Test
    @DisplayName("#8 Micro-Boosts, Rewind Pack & Like Peek: catalog SKUs, benefits, boost priority, rewind & peek")
    void testMicroBoostsRewindAndLikePeek() throws Exception {
        // 1. Store catalog contains all 3 new micro-SKUs
        mockMvc.perform(get("/v1/payments/store/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].sku", hasItems("SPOTLIGHT_BOOST_79", "REWIND_PACK_29", "LIKE_PEEK_49")));

        // 2. Granting SKUs via UpiPaymentService increments balances accurately
        upiPaymentService.grantUserBenefits(userA.getId(), SkuType.REWIND_PACK_29);
        upiPaymentService.grantUserBenefits(userA.getId(), SkuType.LIKE_PEEK_49);
        upiPaymentService.grantUserBenefits(userA.getId(), SkuType.SPOTLIGHT_BOOST_79);

        User updatedA = userRepository.findById(userA.getId()).orElseThrow();
        assertEquals(4, updatedA.getRewindsBalance()); // 1 initial + 3 pack
        assertEquals(2, updatedA.getLikePeeksBalance()); // 1 initial + 1 peek
        assertEquals(2, updatedA.getBoostsBalance()); // 1 initial + 1 boost

        // 3. Activate 30-Min Spotlight Boost
        mockMvc.perform(post("/v1/discovery/boost/activate")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.boostActive").value(true))
                .andExpect(jsonPath("$.boostsBalance").value(1));

        // 4. Discovery feed sees boosted user at top (when userB queries feed)
        DiscoveryDto.DiscoveryFeedRequest feedReq = new DiscoveryDto.DiscoveryFeedRequest();
        feedReq.setLimit(10);
        mockMvc.perform(post("/v1/discovery/feed")
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(feedReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.candidates[0].userId").value(userA.getId().toString()));

        // 5. Rewind: userA passes userB, then rewinds & restores Ananya
        interactionRepository.save(Interaction.builder()
                .actorId(userA.getId())
                .targetId(userB.getId())
                .actionType(ActionType.PASS)
                .build());

        mockMvc.perform(post("/v1/discovery/rewind")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.rewindsBalance").value(3))
                .andExpect(jsonPath("$.restoredCandidate.userId").value(userB.getId().toString()));

        // 6. Like Peek: userB likes userA, then userA spends 1 peek to unlock Ananya
        interactionRepository.save(Interaction.builder()
                .actorId(userB.getId())
                .targetId(userA.getId())
                .actionType(ActionType.LIKE)
                .build());

        mockMvc.perform(post("/v1/discovery/peek-like")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetUserId\":\"" + userB.getId() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.likePeeksBalance").value(1))
                .andExpect(jsonPath("$.revealedCandidate.displayName").value("Ananya"));
    }

    @Test
    @DisplayName("#9 Verified 2-Sided Referrals: anti-farming blocks self/unverified/duplicate & awards both after verification")
    void testTwoSidedVerifiedReferrals() throws Exception {
        // 1. User A gets referral summary & code
        MvcResult refRes = mockMvc.perform(get("/v1/profiles/referral")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.referralCode", org.hamcrest.Matchers.startsWith("BLD")))
                .andReturn();
        String codeA = objectMapper.readTree(refRes.getResponse().getContentAsString()).get("referralCode").asText();

        // 2. Self-referral rejected with 400
        mockMvc.perform(post("/v1/profiles/referral/apply")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + codeA + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        // 3. Unverified User C links User A's code -> unlocked=false (anti-farming: no rewards yet!)
        User userC = userRepository.save(User.builder()
                .phoneE164("+919811100003")
                .gender(Gender.FEMALE)
                .intent(DatingIntent.SERIOUS_DATING)
                .faceVerified(false)
                .boostsBalance(0)
                .hasActivePass(false)
                .build());
        String tokenC = jwtUtil.generateToken(userC.getId(), userC.getPhoneE164());

        mockMvc.perform(post("/v1/profiles/referral/apply")
                        .header("Authorization", "Bearer " + tokenC)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + codeA + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.unlocked").value(false));

        assertFalse(Boolean.TRUE.equals(userRepository.findById(userC.getId()).orElseThrow().getHasActivePass()));
        assertEquals(1, userRepository.findById(userA.getId()).orElseThrow().getBoostsBalance());

        // 4. Verified User B applies User A's code -> immediately unlocks +3 Days VIP & +1 Boost for BOTH
        mockMvc.perform(post("/v1/profiles/referral/apply")
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + codeA + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.unlocked").value(true));

        User refreshedA = userRepository.findById(userA.getId()).orElseThrow();
        User refreshedB = userRepository.findById(userB.getId()).orElseThrow();
        assertTrue(Boolean.TRUE.equals(refreshedA.getHasActivePass()));
        assertTrue(Boolean.TRUE.equals(refreshedB.getHasActivePass()));
        assertEquals(2, refreshedA.getBoostsBalance()); // 1 + 1 reward
        assertEquals(1, refreshedB.getBoostsBalance()); // 0 + 1 reward
        assertEquals(1, refreshedA.getVerifiedReferralCount());

        // 5. Duplicate referral apply on User B rejected
        mockMvc.perform(post("/v1/profiles/referral/apply")
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + codeA + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @DisplayName("#10 SafeDate Timer: start session, active fetch, panic trigger, guardian HTML tracker, I'm Safe & auto-SOS")
    void testSafeDateLifecycleAndGuardianPage() throws Exception {
        // 1. Start 30-minute SafeDate timer
        SafeDateDto.SosStartRequest startReq = new SafeDateDto.SosStartRequest();
        startReq.setSafeSpotId(safeSpot.getId());
        startReq.setEmergencyContacts(List.of("+919900112233"));
        startReq.setGuardianName("Mom");
        startReq.setDurationMinutes(30);

        MvcResult startRes = mockMvc.perform(post("/v1/safe-date/sos/start")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(startReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.durationMinutes").value(30))
                .andExpect(jsonPath("$.cafeName").value("Blue Tokai Coffee Roasters"))
                .andReturn();

        String sessionId = objectMapper.readTree(startRes.getResponse().getContentAsString())
                .get("trackingSessionId").asText();

        // 2. Active session fetch succeeds
        mockMvc.perform(get("/v1/safe-date/sos/active")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trackingSessionId").value(sessionId));

        // 3. Public Guardian HTML page is accessible without auth & renders ACTIVE cafe check-in
        mockMvc.perform(get("/sos/live/" + sessionId))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Blue Tokai Coffee Roasters")))
                .andExpect(content().string(containsString("Active SafeDate Check-In")));

        // 4. Panic SOS escalates session & updates public Guardian page
        mockMvc.perform(post("/v1/safe-date/sos/" + sessionId + "/panic")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SOS_TRIGGERED"));

        mockMvc.perform(get("/sos/live/" + sessionId))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("SOS ALERT TRIGGERED")));

        // 5. Mark I'm Safe -> closes active check-in
        mockMvc.perform(post("/v1/safe-date/sos/" + sessionId + "/safe")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SAFE"));

        mockMvc.perform(get("/v1/safe-date/sos/active")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isNoContent());

        // 6. Scheduler auto-escalates expired ACTIVE session
        SafeDateSession expired = safeDateSessionRepository.save(SafeDateSession.builder()
                .trackingSessionId("sos_expired_01")
                .userId(userB.getId())
                .safeSpotId(safeSpot.getId())
                .cafeName("Blue Tokai Coffee Roasters")
                .cafeAddress("Indiranagar")
                .guardianPhone("+919900112233")
                .status("ACTIVE")
                .durationMinutes(30)
                .expiresAt(OffsetDateTime.now().minusMinutes(2))
                .build());

        notificationSchedulerService.monitorExpiredSafeDateTimers();

        SafeDateSession afterRun = safeDateSessionRepository.findByTrackingSessionId(expired.getTrackingSessionId()).orElseThrow();
        assertEquals("SOS_TRIGGERED", afterRun.getStatus());
        verify(pushNotificationService, atLeastOnce()).sendPushToUser(
                eq(userB.getId()), contains("SafeDate"), anyString(), anyMap()
        );
    }

    @Test
    @DisplayName("Work & Alumni Domain Badge: blocks consumer webmail, verifies corporate/university OTP, and unlinks cleanly")
    @SuppressWarnings("unchecked")
    void testWorkAndAlumniDomainVerificationBadge() throws Exception {
        // 1. Personal webmail rejected with 400
        mockMvc.perform(post("/v1/profiles/domain-badge/send-otp")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"aarav@gmail.com\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("official work or college")));

        // 2. Corporate email resolves WORK organization & caches OTP
        mockMvc.perform(post("/v1/profiles/domain-badge/send-otp")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"aarav@razorpay.com\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orgName").value("Razorpay"))
                .andExpect(jsonPath("$.orgType").value("WORK"));

        Map<String, Object> cache = (Map<String, Object>) ReflectionTestUtils.getField(emailAuthService, "otpCache");
        Object otpEntry = cache.get("aarav@razorpay.com");
        assertNotNull(otpEntry);
        String otpCode = (String) ReflectionTestUtils.invokeGetterMethod(otpEntry, "code");

        // 3. Invalid OTP fails with 400
        mockMvc.perform(post("/v1/profiles/domain-badge/verify")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"aarav@razorpay.com\",\"otp\":\"000000\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        // 4. Valid OTP grants Verified @ Razorpay badge
        mockMvc.perform(post("/v1/profiles/domain-badge/verify")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"aarav@razorpay.com\",\"otp\":\"" + otpCode + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.verifiedOrgName").value("Razorpay"))
                .andExpect(jsonPath("$.verifiedOrgType").value("WORK"));

        // 5. Alumni domain detection (.ac.in -> ALUMNI + IIT Bombay)
        mockMvc.perform(post("/v1/profiles/domain-badge/send-otp")
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"ananya@iitb.ac.in\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orgName").value("IIT Bombay"))
                .andExpect(jsonPath("$.orgType").value("ALUMNI"));

        // 6. Profile response exposes verifiedDomain & org, and DELETE unlinks cleanly
        mockMvc.perform(get("/v1/profiles/me")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verifiedOrgName").value("Razorpay"))
                .andExpect(jsonPath("$.verifiedOrgType").value("WORK"));

        mockMvc.perform(delete("/v1/profiles/domain-badge")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        assertNull(profileRepository.findById(userA.getId()).orElseThrow().getVerifiedOrgName());
    }

    @Test
    @DisplayName("Friend Vouch Links & Zero-Cost Wingman Openers: public HTML form submission, card surfacing, delete, and personalized Hinglish openers")
    void testFriendVouchAndZeroCostOpeners() throws Exception {
        // 1. User B generates vouch token & share URL
        MvcResult vouchRes = mockMvc.perform(get("/v1/profiles/vouches")
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.vouchToken", org.hamcrest.Matchers.startsWith("vch_")))
                .andReturn();
        String vouchToken = objectMapper.readTree(vouchRes.getResponse().getContentAsString())
                .get("vouchToken").asText();

        // 2. Unauthenticated friend opens web form & submits endorsement
        mockMvc.perform(get("/vouch/" + vouchToken))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Vouch for Ananya")));

        mockMvc.perform(post("/vouch/" + vouchToken)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("authorName", "Kabir")
                        .param("relationshipTag", "Flatmate")
                        .param("vouchTag", "Secretly Hilarious 😂")
                        .param("quote", "Makes unbeatable Sunday filter coffee and never cancels plans!"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Wingman Vouch Live!")));

        verify(pushNotificationService, atLeastOnce()).sendPushToUser(
                eq(userB.getId()), contains("Friend Vouch"), contains("Kabir"), anyMap()
        );

        // 3. Discovery card & Personalized Openers endpoint surface friend vouch + Hinglish context
        mockMvc.perform(get("/v1/discovery/openers/" + userB.getId())
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.openers", hasSize(greaterThanOrEqualTo(3))))
                .andExpect(jsonPath("$.openers[0]", containsString("Kabir")));

        // 4. User B removes the vouch cleanly
        List<FriendVouch> savedVouches = friendVouchRepository.findByTargetUserIdOrderByCreatedAtDesc(userB.getId());
        assertEquals(1, savedVouches.size());
        UUID vouchId = savedVouches.get(0).getId();

        mockMvc.perform(delete("/v1/profiles/vouches/" + vouchId)
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        assertEquals(0, friendVouchRepository.countByTargetUserId(userB.getId()));
    }
}
