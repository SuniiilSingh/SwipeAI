package com.match.SwipeAI.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

public class KycDto {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DigiLockerInitiateResponse {
        private String authUrl;
        private String stateToken;
        private String message;
        private boolean simulated;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DigiLockerProofRequest {
        private String stateToken;
        private String code;
        private boolean simulateSuccess = true;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DigiLockerProofResponse {
        private boolean isVerified;
        private boolean isAdult;
        private String gender;
        private String maskedCity;
        private String badge; // "GOLD_SHIELD"
        private String message;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class LivenessRequest {
        private String selfieFrameBase64;
        private String rightFrameBase64;
        private String leftFrameBase64;
        private String actionFrameBase64;
        private String actionType; // "SMILE", "BLINK", "TURN"
        private int headTurnDurationMs;

        @JsonProperty("simulatePass")
        @JsonAlias({"simulatePass", "isSimulatePass"})
        private boolean simulatePass = false;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class LivenessResponse {
        @JsonProperty("isLiveHuman")
        @JsonAlias({"isLiveHuman", "liveHuman"})
        private boolean isLiveHuman;

        private double livenessScore;
        private String status;
        private String message;
        private String selfieUrl;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class FaceMatchRequest {
        private String selfieBase64;
        private String profilePhotoUrl;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class FaceMatchResponse {
        private boolean verified;
        private double similarityScore;
        private double confidencePercent;
        private int selfieFacesDetected;
        private int photoFacesDetected;
        private String status;
        private String message;
        private String selfieUrl;
    }
}
