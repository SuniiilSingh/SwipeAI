package com.match.SwipeAI.service;

import com.match.SwipeAI.model.SafeDateSession;
import com.match.SwipeAI.model.User;
import com.match.SwipeAI.repository.SafeDateSessionRepository;
import com.match.SwipeAI.repository.UserRepository;
import com.match.SwipeAI.service.integration.PushNotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * Scheduled jobs for:
 * 1) Auto-escalating expired SafeDate SOS check-ins (#10)
 * 2) Throttled evening Expo Push re-engagement campaigns (#7)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationSchedulerService {

    private final SafeDateSessionRepository safeDateSessionRepository;
    private final UserRepository userRepository;
    private final PushNotificationService pushNotificationService;

    @Scheduled(fixedDelay = 60000)
    @Transactional
    public void monitorExpiredSafeDateTimers() {
        List<SafeDateSession> expired = safeDateSessionRepository
                .findByStatusAndExpiresAtBefore("ACTIVE", OffsetDateTime.now());
        for (SafeDateSession s : expired) {
            s.setStatus("SOS_TRIGGERED");
            safeDateSessionRepository.save(s);
            log.warn("Auto-triggered SOS escalation for expired SafeDate session {} (user {})",
                    s.getTrackingSessionId(), s.getUserId());
            try {
                pushNotificationService.sendPushToUser(
                        s.getUserId(),
                        "🚨 SafeDate Check-In Missed!",
                        "Your safety timer at " + s.getCafeName() + " expired. Tap to mark yourself safe.",
                        Map.of("type", "SAFEDATE_SOS", "url", "/safe-date")
                );
            } catch (Exception ignored) {}
        }
    }

    /**
     * Peak evening engagement push at 8:00 PM server time, throttled to max 1 per 24h per user.
     */
    @Scheduled(cron = "0 0 20 * * *")
    @Transactional
    public void sendEveningReengagementPushes() {
        OffsetDateTime cutoff = OffsetDateTime.now().minusHours(24);
        List<User> eligible = userRepository
                .findTop100ByLastReengagementPushAtIsNullOrLastReengagementPushAtBefore(cutoff);
        int sent = 0;
        for (User u : eligible) {
            if (!Boolean.TRUE.equals(u.getFaceVerified())) continue;
            u.setLastReengagementPushAt(OffsetDateTime.now());
            userRepository.save(u);
            pushNotificationService.sendPushToUser(
                    u.getId(),
                    "✨ Peak Vibe Hour Is Live!",
                    "Verified singles nearby are active now — check your Micro-Circle & Blind Voice matches.",
                    Map.of("type", "REENGAGEMENT", "url", "/(tabs)/explore")
            );
            sent++;
        }
        if (sent > 0) {
            log.info("Dispatched evening Expo re-engagement notifications to {} verified users", sent);
        }
    }
}
