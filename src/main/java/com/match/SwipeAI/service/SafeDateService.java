package com.match.SwipeAI.service;

import com.match.SwipeAI.dto.SafeDateDto;
import com.match.SwipeAI.model.SafeDateSession;
import com.match.SwipeAI.model.SafeDateSpot;
import com.match.SwipeAI.repository.SafeDateSessionRepository;
import com.match.SwipeAI.repository.SafeDateSpotRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class SafeDateService {

    private final SafeDateSpotRepository safeDateSpotRepository;
    private final SafeDateSessionRepository safeDateSessionRepository;

    public List<SafeDateDto.SafeDateSpotDto> getSafeSpots(String city) {
        List<SafeDateSpot> spots;
        if (city != null && !city.isBlank()) {
            spots = safeDateSpotRepository.findTop50ByCityIgnoreCaseOrderByNameAsc(city.trim());
        } else {
            spots = safeDateSpotRepository.findTop50ByOrderByCityAscNameAsc();
        }

        List<SafeDateDto.SafeDateSpotDto> dtos = new ArrayList<>();
        for (SafeDateSpot s : spots) {
            dtos.add(SafeDateDto.SafeDateSpotDto.builder()
                    .id(s.getId())
                    .name(s.getName())
                    .brand(s.getBrand())
                    .address(s.getAddress())
                    .city(s.getCity())
                    .neighborhood(s.getNeighborhood())
                    .latitude(s.getLatitude())
                    .longitude(s.getLongitude())
                    .discountPercent(s.getDiscountPercent())
                    .couponCode(s.getCouponCode())
                    .sosEnabled(Boolean.TRUE.equals(s.getSosEnabled()))
                    .photoUrl(s.getPhotoUrl())
                    .build());
        }
        return dtos;
    }

    @Transactional
    public SafeDateDto.SosStartResponse startSosSession(UUID userId, SafeDateDto.SosStartRequest request) {
        SafeDateSpot spot = safeDateSpotRepository.findById(request.getSafeSpotId())
                .orElseThrow(() -> new IllegalArgumentException("Safe spot not found"));

        int duration = (request.getDurationMinutes() != null && request.getDurationMinutes() >= 15 && request.getDurationMinutes() <= 360)
                ? request.getDurationMinutes()
                : 60;
        OffsetDateTime now = OffsetDateTime.now();
        OffsetDateTime expiresAt = now.plusMinutes(duration);

        String sessionId = "sos_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String guardianPhone = (request.getEmergencyContacts() != null && !request.getEmergencyContacts().isEmpty())
                ? request.getEmergencyContacts().get(0)
                : "";

        SafeDateSession session = SafeDateSession.builder()
                .trackingSessionId(sessionId)
                .userId(userId)
                .safeSpotId(spot.getId())
                .cafeName(spot.getName())
                .cafeAddress(spot.getAddress())
                .discountCoupon(spot.getCouponCode())
                .guardianPhone(guardianPhone)
                .guardianName(request.getGuardianName())
                .status("ACTIVE")
                .durationMinutes(duration)
                .expiresAt(expiresAt)
                .build();
        safeDateSessionRepository.save(session);

        log.info("Started SafeDate session {} ({} min) for user {} at {}", sessionId, duration, userId, spot.getName());
        return mapToResponse(session, "Safe Date Timer active! Tap 'I'm Safe' before countdown ends.");
    }

    public SafeDateDto.SosStartResponse getActiveSession(UUID userId) {
        return safeDateSessionRepository.findTopByUserIdAndStatusOrderByCreatedAtDesc(userId, "ACTIVE")
                .map(s -> mapToResponse(s, "Active SafeDate check-in restored."))
                .orElse(null);
    }

    @Transactional
    public SafeDateDto.SosStartResponse markSafe(UUID userId, String trackingSessionId) {
        SafeDateSession session = safeDateSessionRepository.findByTrackingSessionId(trackingSessionId)
                .orElseThrow(() -> new IllegalArgumentException("SafeDate session not found"));
        if (!session.getUserId().equals(userId)) {
            throw new SecurityException("Unauthorized");
        }
        session.setStatus("SAFE");
        session.setCheckedInAt(OffsetDateTime.now());
        safeDateSessionRepository.save(session);
        log.info("User {} marked SafeDate session {} SAFE", userId, trackingSessionId);
        return mapToResponse(session, "Glad you are safe! Guardian tracking status updated.");
    }

    @Transactional
    public SafeDateDto.SosStartResponse triggerPanic(UUID userId, String trackingSessionId) {
        SafeDateSession session = safeDateSessionRepository.findByTrackingSessionId(trackingSessionId)
                .orElseThrow(() -> new IllegalArgumentException("SafeDate session not found"));
        if (!session.getUserId().equals(userId)) {
            throw new SecurityException("Unauthorized");
        }
        session.setStatus("SOS_TRIGGERED");
        safeDateSessionRepository.save(session);
        log.warn("SOS ALERT TRIGGERED for user {} on SafeDate session {} at {}", userId, trackingSessionId, session.getCafeName());
        return mapToResponse(session, "SOS Alert Activated! Share this live tracking link with your emergency contact immediately.");
    }

    public SafeDateSession findByToken(String trackingSessionId) {
        return safeDateSessionRepository.findByTrackingSessionId(trackingSessionId).orElse(null);
    }

    private SafeDateDto.SosStartResponse mapToResponse(SafeDateSession session, String msg) {
        return SafeDateDto.SosStartResponse.builder()
                .trackingSessionId(session.getTrackingSessionId())
                .trackingUrl("https://blunderr.in/sos/live/" + session.getTrackingSessionId())
                .cafeName(session.getCafeName())
                .cafeAddress(session.getCafeAddress())
                .discountCoupon(session.getDiscountCoupon())
                .status(session.getStatus())
                .durationMinutes(session.getDurationMinutes())
                .expiresAt(session.getExpiresAt() != null ? session.getExpiresAt().toString() : null)
                .message(msg)
                .build();
    }
}
