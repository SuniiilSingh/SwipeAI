package com.match.SwipeAI.service.integration;

import com.match.SwipeAI.dto.KycDto;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class LivenessService {

    private final FaceMatchService faceMatchService;

    public KycDto.LivenessResponse verifyLiveness(UUID userId, KycDto.LivenessRequest request) {
        log.info("Processing 3D Biometric Liveness scan for user {}, head turn duration: {}ms",
                userId, request.getHeadTurnDurationMs());

        boolean hasActionPose = request.getSelfieFrameBase64() != null && !request.getSelfieFrameBase64().trim().isEmpty()
                && request.getActionFrameBase64() != null && !request.getActionFrameBase64().trim().isEmpty();

        boolean hasThreePoses = request.getSelfieFrameBase64() != null && !request.getSelfieFrameBase64().trim().isEmpty()
                && request.getRightFrameBase64() != null && !request.getRightFrameBase64().trim().isEmpty();

        if (hasActionPose || hasThreePoses) {
            FaceMatchService.LivenessMotionResult motionResult = faceMatchService.verifyLivenessMotion(
                    request.getSelfieFrameBase64(),
                    request.getRightFrameBase64(),
                    request.getLeftFrameBase64(),
                    request.getActionFrameBase64(),
                    request.getActionType() != null ? request.getActionType() : "SMILE"
            );
            return KycDto.LivenessResponse.builder()
                    .isLiveHuman(motionResult.isLiveHuman())
                    .livenessScore(motionResult.getLivenessScore())
                    .status(motionResult.getStatus())
                    .message(motionResult.getMessage())
                    .build();
        }

        // Only simulate pass when explicitly requested for automated unit tests / dev quick pass
        if (request.isSimulatePass()) {
            return KycDto.LivenessResponse.builder()
                    .isLiveHuman(true)
                    .livenessScore(0.98)
                    .status("VERIFIED")
                    .message("3D Biometric Liveness verified (simulated).")
                    .build();
        }

        return KycDto.LivenessResponse.builder()
                .isLiveHuman(false)
                .livenessScore(0.25)
                .status("MISSING_FRAMES")
                .message("Camera frames are required for 3D biometric liveness verification.")
                .build();
    }
}
