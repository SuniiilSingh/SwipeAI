package com.match.SwipeAI.service;

import com.match.SwipeAI.config.FeatureFlagsProperties;
import com.match.SwipeAI.controller.KycController;
import com.match.SwipeAI.dto.KycDto;
import com.match.SwipeAI.model.Profile;
import com.match.SwipeAI.model.User;
import com.match.SwipeAI.repository.ProfileRepository;
import com.match.SwipeAI.repository.UserRepository;
import com.match.SwipeAI.service.integration.DigiLockerKycService;
import com.match.SwipeAI.service.integration.FaceMatchService;
import com.match.SwipeAI.service.integration.LivenessService;
import com.match.SwipeAI.service.integration.R2StorageService;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

public class KycVerificationHardeningTest {

    @Test
    public void testLivenessDefaultDoesNotFakePassWhenFramesMissing() {
        FaceMatchService faceMatchService = Mockito.mock(FaceMatchService.class);
        LivenessService livenessService = new LivenessService(faceMatchService);

        KycDto.LivenessRequest req = new KycDto.LivenessRequest();
        KycDto.LivenessResponse res = livenessService.verifyLiveness(UUID.randomUUID(), req);

        assertFalse(res.isLiveHuman(), "Missing frames with default simulatePass=false must not pass liveness");
        assertEquals("MISSING_FRAMES", res.getStatus());
        assertTrue(res.getLivenessScore() < 0.5);
    }

    @Test
    public void testSubmitSelfieAsyncRejectsDeviceLocalFileUri() {
        DigiLockerKycService digi = Mockito.mock(DigiLockerKycService.class);
        LivenessService liveness = Mockito.mock(LivenessService.class);
        FaceMatchService faceMatch = Mockito.mock(FaceMatchService.class);
        ProfileRepository profileRepo = Mockito.mock(ProfileRepository.class);
        ProfileService profileService = Mockito.mock(ProfileService.class);
        R2StorageService r2 = Mockito.mock(R2StorageService.class);
        UserRepository userRepo = Mockito.mock(UserRepository.class);
        FeatureFlagsProperties flags = new FeatureFlagsProperties();

        KycController controller = new KycController(
                digi, liveness, faceMatch, profileRepo, profileService, r2, userRepo, flags
        );

        KycDto.FaceMatchRequest req = new KycDto.FaceMatchRequest();
        req.setSelfieBase64("file:///data/user/0/app.blunderr/cache/Camera/selfie.jpg");

        ResponseEntity<KycDto.FaceMatchResponse> resp = controller.submitSelfieAsync(UUID.randomUUID(), req);
        assertEquals(HttpStatus.BAD_REQUEST, resp.getStatusCode());
        assertNotNull(resp.getBody());
        assertFalse(resp.getBody().isVerified());
        assertEquals("INVALID_SELFIE_PAYLOAD", resp.getBody().getStatus());
        Mockito.verifyNoInteractions(profileService);
    }

    @Test
    public void testVerifyLivenessUploadsSelfieAndReturnsR2UrlOnce() {
        UUID userId = UUID.randomUUID();
        DigiLockerKycService digi = Mockito.mock(DigiLockerKycService.class);
        LivenessService liveness = Mockito.mock(LivenessService.class);
        FaceMatchService faceMatch = Mockito.mock(FaceMatchService.class);
        ProfileRepository profileRepo = Mockito.mock(ProfileRepository.class);
        ProfileService profileService = Mockito.mock(ProfileService.class);
        R2StorageService r2 = Mockito.mock(R2StorageService.class);
        UserRepository userRepo = Mockito.mock(UserRepository.class);
        FeatureFlagsProperties flags = new FeatureFlagsProperties();

        KycController controller = new KycController(
                digi, liveness, faceMatch, profileRepo, profileService, r2, userRepo, flags
        );

        Mockito.when(liveness.verifyLiveness(Mockito.eq(userId), Mockito.any()))
                .thenReturn(KycDto.LivenessResponse.builder()
                        .isLiveHuman(true)
                        .livenessScore(0.96)
                        .status("VERIFIED")
                        .message("Verified")
                        .build());

        byte[] sampleBytes = new byte[]{1, 2, 3, 4};
        String b64 = "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(sampleBytes);
        Mockito.when(r2.uploadFile(Mockito.anyString(), Mockito.eq("image/jpeg"), Mockito.any()))
                .thenReturn(Map.of("publicUrl", "https://cdn.blunderr.in/selfie_test.jpg"));

        User user = new User();
        user.setId(userId);
        Mockito.when(userRepo.findById(userId)).thenReturn(Optional.of(user));
        Mockito.when(profileRepo.findById(userId)).thenReturn(Optional.of(Profile.builder().userId(userId).build()));

        KycDto.LivenessRequest req = new KycDto.LivenessRequest();
        req.setSelfieFrameBase64(b64);

        ResponseEntity<KycDto.LivenessResponse> resp = controller.verifyLiveness(userId, req);
        assertEquals(HttpStatus.OK, resp.getStatusCode());
        assertNotNull(resp.getBody());
        assertTrue(resp.getBody().isLiveHuman());
        assertEquals("https://cdn.blunderr.in/selfie_test.jpg", resp.getBody().getSelfieUrl());
        Mockito.verify(profileService, Mockito.times(1)).triggerAsyncSelfieVerification(userId);
    }

    @Test
    public void testFaceMatchServiceRejectsLocalFileBeforeBatchHttpCall() {
        FeatureFlagsProperties flags = new FeatureFlagsProperties();
        flags.getFeatures().getFacematch().setEnabled(true);
        FaceMatchService service = new FaceMatchService(flags);

        FaceMatchService.BatchMatchResult res = service.matchAllPhotos(
                "file:///storage/emulated/0/selfie.jpg",
                List.of(FaceMatchService.PhotoSlotItemDto.builder().slot(1).photoUrl("https://cdn.blunderr.in/p1.jpg").build())
        );

        assertFalse(res.isProfileVerified());
        assertEquals("NO_FACE_IN_SELFIE", res.getOverallStatus());
    }
}
