package com.match.SwipeAI.controller;

import com.match.SwipeAI.dto.AuthDto;
import com.match.SwipeAI.model.User;
import com.match.SwipeAI.repository.UserRepository;
import com.match.SwipeAI.service.AuthService;
import com.match.SwipeAI.service.ProfileService;
import com.match.SwipeAI.service.integration.OtpService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.UUID;

/**
 * Authentication and Session Controller.
 * Provides endpoints for mobile OTP and WhatsApp 1-tap instant verification,
 * as well as secure OTP-verified account and data deletion per App Store & DPDP rules.
 */
@CrossOrigin
@RestController
@RequestMapping("/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final com.match.SwipeAI.config.FeatureFlagsProperties properties;
    private final UserRepository userRepository;
    private final ProfileService profileService;
    private final OtpService otpService;
    private final com.match.SwipeAI.service.EmailAuthService emailAuthService;

    /**
     * Dispatch an OTP to the given phone number via WhatsApp or domestic SMS.
     *
     * @param request Contains phone number in E.164 format (+918910653499)
     * @return Confirmation response with channel and OTP length
     */
    @PostMapping("/otp/send")
    public ResponseEntity<Map<String, Object>> sendOtp(@Valid @RequestBody AuthDto.SendOtpRequest request) {
        String channel = (request.getChannel() != null && !request.getChannel().isBlank())
                ? request.getChannel().toLowerCase().trim()
                : "sms";
        authService.sendOtp(request.getPhoneE164(), channel);
        String channelName = "whatsapp".equalsIgnoreCase(channel) ? "WhatsApp" : "SMS";

        boolean isMock = otpService.isMockOtpEnabled();
        String message = isMock
                ? "⚡ Test Mode Active: Use verification code 123456"
                : "OTP sent via " + channelName;

        return ResponseEntity.ok(Map.of(
                "status", "success",
                "channel", channel,
                "message", message,
                "isMockOtp", isMock,
                "mockOtp", isMock ? "123456" : "",
                "otpLength", 6
        ));
    }

    /**
     * Verify mobile OTP and create or authenticate user session.
     *
     * @param request Contains phone, entered OTP, intent, gender, and birth date
     * @return AuthResponse with signed JWT bearer token and verification badges
     */
    @PostMapping("/otp/verify")
    public ResponseEntity<AuthDto.AuthResponse> verifyOtp(@Valid @RequestBody AuthDto.VerifyOtpRequest request) {
        AuthDto.AuthResponse response = authService.verifyOtpAndLogin(request);
        return ResponseEntity.ok(response);
    }

    /**
     * Authenticate via WhatsApp 1-tap instant login, avoiding Indian telecom SMS drops.
     *
     * @param request WhatsApp auth payload
     * @return AuthResponse with JWT and WhatsApp Verified badge
     */
    @PostMapping("/whatsapp/login")
    public ResponseEntity<AuthDto.AuthResponse> loginWhatsApp(@Valid @RequestBody AuthDto.WhatsAppLoginRequest request) {
        AuthDto.AuthResponse response = authService.loginWithWhatsApp(request);
        return ResponseEntity.ok(response);
    }

    /**
     * Authenticate via Firebase Phone Auth ID Token.
     */
    @PostMapping("/firebase-login")
    public ResponseEntity<AuthDto.AuthResponse> firebaseLogin(@Valid @RequestBody AuthDto.FirebaseLoginRequest request) {
        AuthDto.AuthResponse response = authService.loginWithFirebase(request);
        return ResponseEntity.ok(response);
    }

    /**
     * Authenticate via Google Sign-In / Google One-Tap.
     */
    @PostMapping("/google-login")
    public ResponseEntity<AuthDto.AuthResponse> googleLogin(@Valid @RequestBody AuthDto.GoogleLoginRequest request) {
        AuthDto.AuthResponse response = authService.loginWithGoogle(request);
        return ResponseEntity.ok(response);
    }

    /**
     * Dispatch single-use 6-digit verification code to target email.
     */
    @PostMapping("/email/send-otp")
    public ResponseEntity<Map<String, Object>> sendEmailOtp(@Valid @RequestBody AuthDto.SendEmailOtpRequest request) {
        String status = authService.sendEmailOtp(request.getEmail());
        return ResponseEntity.ok(Map.of(
                "status", "success",
                "message", "Verification code dispatched to your email",
                "email", request.getEmail()
        ));
    }

    /**
     * Verify email 6-digit OTP code and login or register.
     */
    @PostMapping("/email/verify-otp")
    public ResponseEntity<AuthDto.AuthResponse> verifyEmailOtp(@Valid @RequestBody AuthDto.VerifyEmailOtpRequest request) {
        AuthDto.AuthResponse response = authService.verifyEmailOtpAndLogin(request);
        return ResponseEntity.ok(response);
    }

    /**
     * Link mobile number to an authenticated user (Step 2 post-login).
     */
    @PostMapping("/link-phone")
    public ResponseEntity<AuthDto.AuthResponse> linkPhone(
            @AuthenticationPrincipal UUID userId,
            @Valid @RequestBody AuthDto.LinkPhoneRequest request) {
        if (userId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required to link phone number.");
        }
        AuthDto.AuthResponse response = authService.linkPhoneNumber(userId, request.getPhoneE164());
        return ResponseEntity.ok(response);
    }

    /**
     * Get active authentication provider configuration and fallbacks.
     */
    @GetMapping("/config")
    public ResponseEntity<Map<String, Object>> getAuthConfig() {
        com.match.SwipeAI.config.FeatureFlagsProperties.Firebase firebase = properties.getFeatures().getFirebase();
        com.match.SwipeAI.config.FeatureFlagsProperties.SecondaryOtp secondary = properties.getFeatures().getSecondaryOtp();

        boolean hasFirebase = firebase != null && firebase.isEnabled();
        boolean hasSecondary = secondary != null && secondary.isEnabled() && secondary.getApiKey() != null && !secondary.getApiKey().isBlank();

        String secondaryProvider = "none";
        if (secondary != null && secondary.isEnabled()) {
            secondaryProvider = secondary.getProvider();
        }

        return ResponseEntity.ok(Map.of(
                "primaryProvider", "firebase",
                "firebaseEnabled", hasFirebase,
                "firebaseConfig", Map.of(
                        "apiKey", firebase != null ? firebase.getApiKey() : "",
                        "projectId", firebase != null ? firebase.getProjectId() : "",
                        "authDomain", firebase != null ? firebase.getAuthDomain() : ""
                ),
                "secondaryConfigured", hasSecondary,
                "secondaryProvider", secondaryProvider,
                "isMockOtp", otpService.isMockOtpEnabled()
        ));
    }

    /**
     * Dispatch OTP to user's registered phone number or email address for account and data deletion verification.
     */
    @PostMapping("/delete-account/send-otp")
    public ResponseEntity<Map<String, Object>> sendDeleteAccountOtp(@RequestBody Map<String, String> body) {
        String rawInput = body != null ? body.get("identifier") : null;
        if (rawInput == null || rawInput.isBlank()) {
            rawInput = body != null ? body.get("phone") : null;
        }
        if (rawInput == null || rawInput.isBlank()) {
            rawInput = body != null ? body.get("email") : null;
        }
        if (rawInput == null || rawInput.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Registered mobile number or email address is required.");
        }

        final String target = rawInput.trim();
        boolean isEmail = target.contains("@") || com.match.SwipeAI.service.EmailAuthService.isValidEmail(target);

        if (isEmail) {
            String cleanEmail = com.match.SwipeAI.service.EmailAuthService.normalizeEmail(target);
            if (!com.match.SwipeAI.service.EmailAuthService.isValidEmail(cleanEmail)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Please enter a valid email address (e.g. name@example.com).");
            }
            User user = userRepository.findByEmailIgnoreCase(cleanEmail)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                            "No registered account found with email " + cleanEmail + ". Please check your email address."));

            emailAuthService.sendOtp(cleanEmail);
            String masked = maskEmailHelper(cleanEmail);

            return ResponseEntity.ok(Map.of(
                    "status", "success",
                    "type", "email",
                    "identifierMasked", masked,
                    "phoneMasked", masked,
                    "message", "Verification code sent to " + masked + ". Code expires in 5 minutes.",
                    "isMockOtp", false
            ));
        } else {
            String normalized = AuthService.normalizePhone(target);
            User user = userRepository.findByPhoneE164(normalized)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                            "No registered account found with mobile number " + target + ". Please check your number."));

            otpService.sendOtp(normalized, "sms");
            boolean isMock = otpService.isMockOtpEnabled();
            String masked = maskPhoneHelper(normalized);

            return ResponseEntity.ok(Map.of(
                    "status", "success",
                    "type", "phone",
                    "identifierMasked", masked,
                    "phoneMasked", masked,
                    "message", "Verification OTP sent to " + masked,
                    "isMockOtp", isMock,
                    "mockOtp", isMock ? "123456" : ""
            ));
        }
    }

    /**
     * Verify submitted OTP, record user churn remarks, and purge account per DPDP / App Store rules.
     */
    @PostMapping("/delete-account/verify-and-delete")
    public ResponseEntity<Map<String, Object>> verifyAndDeleteAccount(
            @RequestBody Map<String, String> body,
            HttpServletRequest request) {
        String identifier = body != null ? body.get("identifier") : null;
        if (identifier == null || identifier.isBlank()) {
            identifier = body != null ? body.get("phone") : null;
        }
        if (identifier == null || identifier.isBlank()) {
            identifier = body != null ? body.get("email") : null;
        }
        String otp = body != null ? body.get("otp") : null;
        String reason = body != null ? body.get("reason") : "WEB_DATA_DELETION";
        String remarks = body != null ? body.get("remarks") : null;

        if (identifier == null || identifier.isBlank() || otp == null || otp.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mobile number or email, and verification code are required.");
        }

        identifier = identifier.trim();
        boolean isEmail = identifier.contains("@") || com.match.SwipeAI.service.EmailAuthService.isValidEmail(identifier);
        User user;
        String masked;

        if (isEmail) {
            String cleanEmail = com.match.SwipeAI.service.EmailAuthService.normalizeEmail(identifier);
            com.match.SwipeAI.service.EmailAuthService.VerifyResult result = emailAuthService.verifyOtpResult(cleanEmail, otp.trim());
            if (result == com.match.SwipeAI.service.EmailAuthService.VerifyResult.EXPIRED) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Verification code has expired (valid for 5 minutes). Please request a new code.");
            }
            if (result != com.match.SwipeAI.service.EmailAuthService.VerifyResult.SUCCESS) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid verification code. Please check and try again.");
            }
            user = userRepository.findByEmailIgnoreCase(cleanEmail)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found or already deleted."));
            masked = maskEmailHelper(cleanEmail);
        } else {
            String normalized = AuthService.normalizePhone(identifier);
            boolean valid = otpService.verifyOtp(normalized, otp.trim());
            if (!valid) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid or expired verification code. Please try again.");
            }
            user = userRepository.findByPhoneE164(normalized)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found or already deleted."));
            masked = maskPhoneHelper(normalized);
        }

        String clientIp = request.getHeader("X-Forwarded-For");
        if (clientIp == null || clientIp.isBlank()) clientIp = request.getRemoteAddr();
        String userAgent = request.getHeader("User-Agent");

        profileService.deleteProfileWithAudit(user.getId(), isEmail ? "WEB_EMAIL_OTP_VERIFIED" : "WEB_OTP_VERIFIED", reason, remarks, clientIp, userAgent);

        return ResponseEntity.ok(Map.of(
                "status", "success",
                "message", "Your account and all associated personal data have been permanently erased from BlunderR.",
                "type", isEmail ? "email" : "phone",
                "identifierMasked", masked,
                "phoneMasked", masked
        ));
    }

    private String maskEmailHelper(String email) {
        if (email == null || !email.contains("@")) return email;
        String[] parts = email.split("@", 2);
        String name = parts[0];
        String domain = parts[1];
        if (name.length() <= 2) {
            return name.charAt(0) + "*@" + domain;
        }
        return name.substring(0, 2) + "****" + name.charAt(name.length() - 1) + "@" + domain;
    }

    private String maskPhoneHelper(String p) {
        if (p == null || p.length() < 7) return p;
        int len = p.length();
        return p.substring(0, 3) + " " + p.substring(3, Math.min(5, len)) + "*****" + p.substring(Math.max(0, len - 3));
    }
}
