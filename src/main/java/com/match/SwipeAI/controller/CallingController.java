package com.match.SwipeAI.controller;

import com.match.SwipeAI.dto.CallingDto;
import com.match.SwipeAI.enums.MatchStatus;
import com.match.SwipeAI.model.Match;
import com.match.SwipeAI.model.Profile;
import com.match.SwipeAI.model.User;
import com.match.SwipeAI.model.VirtualChaiCall;
import com.match.SwipeAI.repository.MatchRepository;
import com.match.SwipeAI.repository.ProfileRepository;
import com.match.SwipeAI.repository.UserRepository;
import com.match.SwipeAI.repository.VirtualChaiCallRepository;
import com.match.SwipeAI.service.integration.LiveKitCallingService;
import com.match.SwipeAI.service.integration.PushNotificationService;
import com.match.SwipeAI.websocket.ChatWebSocketHandler;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Masked Audio & Video Calling (Virtual Chai) Controller.
 * Enforces Combined Option A (VIP Unlimited) + Option B (Standalone Audio/Video Call Packs)
 * with caller-pays metering only on CALL_ACCEPTED.
 */
@Slf4j
@RestController
@RequestMapping("/v1/calling")
@RequiredArgsConstructor
public class CallingController {

    private final LiveKitCallingService liveKitCallingService;
    private final ProfileRepository profileRepository;
    private final MatchRepository matchRepository;
    private final UserRepository userRepository;
    private final VirtualChaiCallRepository virtualChaiCallRepository;
    private final ChatWebSocketHandler webSocketHandler;
    private final PushNotificationService pushNotificationService;

    private boolean isEntitlementPassActive(User user) {
        return Boolean.TRUE.equals(user.getHasActivePass())
                && (user.getPassExpiry() == null || user.getPassExpiry().isAfter(OffsetDateTime.now()));
    }

    /**
     * Create a masked "Virtual Chai" WebRTC room session and notify the recipient in real-time.
     * Gated to VIP Pass holders (Option A) or users with Audio/Video Call Credits (Option B).
     */
    @PostMapping("/virtual-chai/session")
    public ResponseEntity<?> createVirtualChaiSession(
            @AuthenticationPrincipal UUID userId,
            @RequestBody CallingDto.VirtualChaiSessionRequest request) {

        User caller = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));

        boolean hasPass = isEntitlementPassActive(caller);
        int audioCredits = caller.getAudioCallCredits() != null ? caller.getAudioCallCredits() : 0;
        int videoCredits = caller.getVideoCallCredits() != null ? caller.getVideoCallCredits() : 0;
        boolean allowed = request.isVideo()
                ? (hasPass || videoCredits > 0)
                : (hasPass || audioCredits > 0 || videoCredits > 0);

        if (!allowed) {
            return ResponseEntity.status(402).body(Map.of(
                    "error", "CALL_PURCHASE_REQUIRED",
                    "code", "CALL_PURCHASE_REQUIRED",
                    "isVideo", request.isVideo(),
                    "audioCallCredits", audioCredits,
                    "videoCallCredits", videoCredits,
                    "message", request.isVideo()
                            ? "Unlock a VIP Pass or ₹79 Video Virtual Chai Pack to start HD Video calling."
                            : "Unlock a VIP Pass or ₹39 Audio Virtual Chai Pack to start Masked Audio calling."
            ));
        }

        Match match = matchRepository.findById(request.getMatchId()).orElse(null);
        if (match != null) {
            if (!match.getUserAId().equals(userId) && !match.getUserBId().equals(userId)) {
                return ResponseEntity.status(403).body(Map.of("error", "Not a participant in this match"));
            }
            if (match.getStatus() == MatchStatus.EXPIRED || match.getStatus() == MatchStatus.UNMATCHED) {
                return ResponseEntity.badRequest().body(Map.of("error", "Match is no longer active"));
            }
        }

        Profile callerProfile = profileRepository.findById(userId).orElse(null);
        String callerName = callerProfile != null ? callerProfile.getDisplayName() : "Caller";
        String callerPhoto = callerProfile != null
                ? (callerProfile.getPhoto1() != null ? callerProfile.getPhoto1() : callerProfile.getSelfieUrl())
                : null;

        UUID recipientId = null;
        String recipientName = "Match Partner";

        if (match != null) {
            recipientId = match.getUserAId().equals(userId) ? match.getUserBId() : match.getUserAId();
            Profile recipientProfile = profileRepository.findById(recipientId).orElse(null);
            if (recipientProfile != null && recipientProfile.getDisplayName() != null) {
                recipientName = recipientProfile.getDisplayName();
            }
        }

        String roomName = "chai_" + request.getMatchId().toString().substring(0, 8) + "_" + (System.currentTimeMillis() % 100000);

        // 1. Generate session credentials for caller
        CallingDto.VirtualChaiSessionResponse callerSession = liveKitCallingService.createCallingSession(
                request.getMatchId(),
                roomName,
                userId,
                callerName,
                recipientName,
                request.isVideo()
        );

        // Record ringing call (billed only upon CALL_ACCEPTED)
        virtualChaiCallRepository.save(VirtualChaiCall.builder()
                .matchId(request.getMatchId())
                .callerId(userId)
                .recipientId(recipientId)
                .roomName(roomName)
                .isVideo(request.isVideo())
                .status("RINGING")
                .creditDeducted(false)
                .build());

        // 2. Generate counterpart session and notify recipient in real-time (answering is always FREE)
        if (recipientId != null) {
            CallingDto.VirtualChaiSessionResponse recipientSession = liveKitCallingService.createCallingSession(
                    request.getMatchId(),
                    roomName,
                    recipientId,
                    recipientName,
                    callerName,
                    request.isVideo()
            );

            // Broadcast real-time CALL_INCOMING event to recipient over WebSocket
            Map<String, Object> callInvite = new HashMap<>();
            callInvite.put("type", "CALL_INCOMING");
            callInvite.put("matchId", request.getMatchId().toString());
            callInvite.put("callerId", userId.toString());
            callInvite.put("callerName", callerName);
            callInvite.put("callerPhoto", callerPhoto);
            callInvite.put("isVideo", request.isVideo());
            callInvite.put("session", recipientSession);

            webSocketHandler.sendMessageToUser(recipientId.toString(), callInvite);
            log.info("[VIRTUAL CHAI] Dispatched CALL_INCOMING WS event from {} to recipient {}", callerName, recipientId);

            // Send high-priority Push Notification to recipient device
            String callTypeLabel = request.isVideo() ? "Video" : "Audio";
            pushNotificationService.sendChatMessageNotification(
                    recipientId,
                    request.getMatchId(),
                    callerName,
                    "📞 Incoming " + callTypeLabel + " Virtual Chai Date..."
            );
        }

        return ResponseEntity.ok(callerSession);
    }

    /**
     * Send WebRTC call signaling events (CALL_ACCEPTED, CALL_DECLINED, CALL_ENDED)
     */
    @PostMapping("/virtual-chai/signal")
    @Transactional
    public ResponseEntity<Map<String, Object>> sendCallSignal(
            @AuthenticationPrincipal UUID userId,
            @RequestBody CallingDto.CallSignalRequest request) {

        Match match = matchRepository.findById(request.getMatchId()).orElse(null);
        if (match != null) {
            if (!match.getUserAId().equals(userId) && !match.getUserBId().equals(userId)) {
                return ResponseEntity.status(403).body(Map.of("error", "Unauthorized"));
            }

            if ("CALL_ACCEPTED".equals(request.getSignalType())) {
                virtualChaiCallRepository.findTopByMatchIdOrderByCreatedAtDesc(request.getMatchId()).ifPresent(call -> {
                    if ("RINGING".equals(call.getStatus())) {
                        call.setStatus("CONNECTED");
                        call.setConnectedAt(OffsetDateTime.now());
                        if (!Boolean.TRUE.equals(call.getCreditDeducted())) {
                            userRepository.findById(call.getCallerId()).ifPresent(caller -> {
                                if (!isEntitlementPassActive(caller)) {
                                    int audioCr = caller.getAudioCallCredits() != null ? caller.getAudioCallCredits() : 0;
                                    int videoCr = caller.getVideoCallCredits() != null ? caller.getVideoCallCredits() : 0;
                                    if (Boolean.TRUE.equals(call.getIsVideo())) {
                                        caller.setVideoCallCredits(Math.max(0, videoCr - 1));
                                    } else if (audioCr > 0) {
                                        caller.setAudioCallCredits(audioCr - 1);
                                    } else if (videoCr > 0) {
                                        caller.setVideoCallCredits(videoCr - 1);
                                    }
                                    userRepository.save(caller);
                                }
                            });
                            call.setCreditDeducted(true);
                        }
                        virtualChaiCallRepository.save(call);
                    }
                });
            } else if ("CALL_DECLINED".equals(request.getSignalType()) || "CALL_ENDED".equals(request.getSignalType())) {
                virtualChaiCallRepository.findTopByMatchIdOrderByCreatedAtDesc(request.getMatchId()).ifPresent(call -> {
                    if ("RINGING".equals(call.getStatus()) || "CONNECTED".equals(call.getStatus())) {
                        call.setStatus("CALL_DECLINED".equals(request.getSignalType()) ? "DECLINED" : "ENDED");
                        call.setEndedAt(OffsetDateTime.now());
                        virtualChaiCallRepository.save(call);
                    }
                });
            }

            UUID recipientId = match.getUserAId().equals(userId) ? match.getUserBId() : match.getUserAId();

            Map<String, Object> signal = new HashMap<>();
            signal.put("type", request.getSignalType());
            signal.put("matchId", request.getMatchId().toString());
            signal.put("senderId", userId.toString());
            if (request.getAudioUrl() != null && !request.getAudioUrl().isBlank()) {
                signal.put("audioUrl", request.getAudioUrl().trim());
            }
            if (request.getDurationSec() != null) {
                signal.put("durationSec", request.getDurationSec());
            }

            webSocketHandler.sendMessageToUser(recipientId.toString(), signal);
            log.info("[VIRTUAL CHAI] Forwarded call signal {} from {} to recipient {}",
                    request.getSignalType(), userId, recipientId);
        }

        return ResponseEntity.ok(Map.of("status", "DELIVERED", "signal", request.getSignalType()));
    }
}
