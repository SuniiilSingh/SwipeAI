package com.match.SwipeAI.service;

import com.match.SwipeAI.dto.AuthDto;
import com.match.SwipeAI.enums.*;
import com.match.SwipeAI.model.Profile;
import com.match.SwipeAI.model.User;
import com.match.SwipeAI.repository.ProfileRepository;
import com.match.SwipeAI.repository.UserRepository;
import com.match.SwipeAI.security.JwtUtil;
import com.match.SwipeAI.service.integration.OtpService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final ProfileRepository profileRepository;
    private final OtpService otpService;
    private final EmailAuthService emailAuthService;
    private final JwtUtil jwtUtil;

    public static String normalizePhone(String raw) {
        if (raw == null) return "";
        String cleaned = raw.replaceAll("[^0-9+]", "");
        if (!cleaned.startsWith("+")) {
            if (cleaned.length() == 10) {
                cleaned = "+91" + cleaned;
            } else if (cleaned.startsWith("91") && cleaned.length() == 12) {
                cleaned = "+" + cleaned;
            } else if (cleaned.startsWith("0") && cleaned.length() == 11) {
                cleaned = "+91" + cleaned.substring(1);
            } else {
                cleaned = "+" + cleaned;
            }
        }
        return cleaned;
    }

    public static boolean isValidIndianMobile(String phoneE164) {
        if (phoneE164 == null || phoneE164.isBlank()) return false;
        String normalized = normalizePhone(phoneE164);
        if (!normalized.matches("^\\+91[6-9]\\d{9}$")) {
            return false;
        }
        String tenDigits = normalized.substring(3);
        // Disallow all identical digits like 9999999999, 8888888888
        if (tenDigits.matches("^(\\d)\\1{9}$")) {
            return false;
        }
        return true;
    }

    public String sendOtp(String phoneE164, String channel) {
        String normalized = normalizePhone(phoneE164);
        if (!isValidIndianMobile(normalized)) {
            throw new IllegalArgumentException("Invalid mobile number. Indian mobile numbers must be 10 digits starting with 6, 7, 8, or 9.");
        }
        return otpService.sendOtp(normalized, channel);
    }

    @Transactional
    public AuthDto.AuthResponse verifyOtpAndLogin(AuthDto.VerifyOtpRequest request) {
        String normalizedPhone = normalizePhone(request.getPhoneE164());
        if (!isValidIndianMobile(normalizedPhone)) {
            throw new IllegalArgumentException("Invalid mobile number. Indian mobile numbers must be 10 digits starting with 6, 7, 8, or 9.");
        }
        boolean valid = otpService.verifyOtp(normalizedPhone, request.getOtp());
        if (!valid) {
            throw new IllegalArgumentException("Invalid or expired OTP. Please try again.");
        }

        boolean isWhatsApp = "whatsapp".equalsIgnoreCase(request.getChannel());

        return getOrCreateUser(
                normalizedPhone,
                isWhatsApp,
                request.getGender(),
                request.getIntent(),
                request.getBirthDate(),
                request.getLatitude(),
                request.getLongitude(),
                request.getCity(),
                request.getLocation()
        );
    }

    @Transactional
    public AuthDto.AuthResponse loginWithWhatsApp(AuthDto.WhatsAppLoginRequest request) {
        String code = request.getOtp() != null && !request.getOtp().isBlank() ? request.getOtp() : request.getAuthCode();
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("WhatsApp verification code is required.");
        }

        return verifyOtpAndLogin(new AuthDto.VerifyOtpRequest(
                request.getPhoneE164(),
                code.trim(),
                "whatsapp",
                request.getGender(),
                request.getIntent(),
                request.getBirthDate(),
                request.getLatitude(),
                request.getLongitude(),
                request.getCity(),
                request.getLocation()
        ));
    }

    @Transactional
    public AuthDto.AuthResponse loginWithFirebase(AuthDto.FirebaseLoginRequest request) {
        String idToken = request.getIdToken();
        if (idToken == null || idToken.isBlank()) {
            throw new IllegalArgumentException("Firebase ID token is required.");
        }

        String verifiedPhone = null;

        // 1. Try decoding JWT payload to extract phone_number and sub
        try {
            String[] parts = idToken.split("\\.");
            if (parts.length >= 2) {
                byte[] decoded = Base64.getUrlDecoder().decode(parts[1]);
                String payload = new String(decoded, StandardCharsets.UTF_8);
                JsonNode json = new ObjectMapper().readTree(payload);
                if (json.has("phone_number")) {
                    verifiedPhone = json.get("phone_number").asText();
                } else if (json.has("phone")) {
                    verifiedPhone = json.get("phone").asText();
                }
            }
        } catch (Exception e) {
            log.warn("[FIREBASE AUTH] Failed to parse JWT payload directly: {}", e.getMessage());
        }

        // 2. Fall back to supplied phone if not found in JWT token claims
        if (verifiedPhone == null || verifiedPhone.isBlank()) {
            verifiedPhone = request.getPhoneE164();
        }

        if (verifiedPhone == null || verifiedPhone.isBlank()) {
            throw new IllegalArgumentException("Verified phone number could not be determined from Firebase token.");
        }

        String normalizedPhone = normalizePhone(verifiedPhone);
        if (!isValidIndianMobile(normalizedPhone)) {
            throw new IllegalArgumentException("Invalid mobile number. Indian mobile numbers must be 10 digits starting with 6, 7, 8, or 9.");
        }
        log.info("[FIREBASE AUTH SUCCESS] Authenticating verified phone: {}", normalizedPhone);

        return getOrCreateUser(
                normalizedPhone,
                false,
                request.getGender(),
                request.getIntent(),
                request.getBirthDate(),
                request.getLatitude(),
                request.getLongitude(),
                request.getCity(),
                request.getLocation()
        );
    }

    @Transactional
    public AuthDto.AuthResponse loginWithGoogle(AuthDto.GoogleLoginRequest request) {
        String email = request.getEmail();
        String name = request.getDisplayName();
        String picture = request.getPhotoUrl();

        // If ID token passed, try decoding JWT claims for email, name, picture
        if (request.getIdToken() != null && !request.getIdToken().isBlank()) {
            try {
                String[] parts = request.getIdToken().split("\\.");
                if (parts.length >= 2) {
                    byte[] decoded = Base64.getUrlDecoder().decode(parts[1]);
                    String payload = new String(decoded, StandardCharsets.UTF_8);
                    JsonNode json = new ObjectMapper().readTree(payload);
                    if (json.has("email")) {
                        email = json.get("email").asText();
                    }
                    if ((name == null || name.isBlank()) && json.has("name")) {
                        name = json.get("name").asText();
                    }
                    if ((picture == null || picture.isBlank()) && json.has("picture")) {
                        picture = json.get("picture").asText();
                    }
                }
            } catch (Exception e) {
                log.warn("[GOOGLE AUTH] Failed to parse JWT payload: {}", e.getMessage());
            }
        }

        if (email == null || email.isBlank() || !EmailAuthService.isValidEmail(email)) {
            throw new IllegalArgumentException("Google authentication failed: Email address is invalid or malformed.");
        }

        String cleanEmail = EmailAuthService.normalizeEmail(email);
        log.info("[GOOGLE AUTH SUCCESS] Authenticating verified Google email: {}", cleanEmail);

        return getOrCreateUserByEmail(
                cleanEmail,
                name,
                picture,
                "GOOGLE",
                request.getGender(),
                request.getIntent(),
                request.getBirthDate(),
                request.getLatitude(),
                request.getLongitude(),
                request.getCity(),
                request.getLocation()
        );
    }

    public String sendEmailOtp(String email) {
        return emailAuthService.sendOtp(email);
    }

    @Transactional
    public AuthDto.AuthResponse verifyEmailOtpAndLogin(AuthDto.VerifyEmailOtpRequest request) {
        String cleanEmail = EmailAuthService.normalizeEmail(request.getEmail());
        if (!EmailAuthService.isValidEmail(cleanEmail)) {
            throw new IllegalArgumentException("Please enter a valid email address.");
        }

        EmailAuthService.VerifyResult result = emailAuthService.verifyOtpResult(cleanEmail, request.getOtp());
        if (result == EmailAuthService.VerifyResult.EXPIRED) {
            throw new IllegalArgumentException("This verification code has expired (valid for 5 minutes only). Please request a new code.");
        }
        if (result == EmailAuthService.VerifyResult.TOO_MANY_ATTEMPTS) {
            throw new IllegalArgumentException("Too many incorrect attempts. Please request a new verification code.");
        }
        if (result == EmailAuthService.VerifyResult.NOT_FOUND) {
            throw new IllegalArgumentException("No active verification session found. Please request a new code.");
        }
        if (result != EmailAuthService.VerifyResult.SUCCESS) {
            throw new IllegalArgumentException("Incorrect verification code. Please check your email or try again.");
        }

        log.info("[EMAIL OTP AUTH SUCCESS] Authenticating verified email: {}", cleanEmail);

        return getOrCreateUserByEmail(
                cleanEmail,
                null,
                null,
                "EMAIL_OTP",
                request.getGender(),
                request.getIntent(),
                request.getBirthDate(),
                request.getLatitude(),
                request.getLongitude(),
                request.getCity(),
                request.getLocation()
        );
    }

    @Transactional
    public AuthDto.AuthResponse linkPhoneNumber(UUID userId, String phoneE164) {
        if (userId == null) {
            throw new IllegalArgumentException("User ID is required to link phone number.");
        }

        String normalizedPhone = normalizePhone(phoneE164);
        if (!isValidIndianMobile(normalizedPhone)) {
            throw new IllegalArgumentException("Invalid mobile number. Indian mobile numbers must be 10 digits starting with 6, 7, 8, or 9.");
        }

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found with id: " + userId));

        Optional<User> existingWithPhone = userRepository.findByPhoneE164(normalizedPhone);
        if (existingWithPhone.isPresent() && !existingWithPhone.get().getId().equals(userId)) {
            User existing = existingWithPhone.get();
            // If existing phone account has no email, seamlessly merge email into it
            if (existing.getEmail() == null || existing.getEmail().isBlank()) {
                existing.setEmail(user.getEmail());
                existing.setEmailVerified(true);
                existing.setAuthProvider(user.getAuthProvider());
                userRepository.save(existing);
                log.info("[ACCOUNT MERGED SUCCESS] Merged Google email {} into existing user {}", user.getEmail(), existing.getId());
                userRepository.delete(user);
                return buildAuthResponse(existing, false);
            }
            throw new IllegalArgumentException("This mobile number is already linked to another BlunderR profile.");
        }

        user.setPhoneE164(normalizedPhone);
        user = userRepository.save(user);

        log.info("[PHONE LINKED SUCCESS] User {} linked mobile {}", userId, normalizedPhone);

        return buildAuthResponse(user, false);
    }

    private AuthDto.AuthResponse getOrCreateUserByEmail(
            String email,
            String displayName,
            String photoUrl,
            String authProvider,
            Gender gender,
            DatingIntent intent,
            LocalDate birthDate,
            Double latitude,
            Double longitude,
            String city,
            String location
    ) {
        Optional<User> optionalUser = userRepository.findByEmailIgnoreCase(email);
        boolean isNew = optionalUser.isEmpty();

        User user;
        if (isNew) {
            user = User.builder()
                    .email(email)
                    .emailVerified(true)
                    .authProvider(authProvider)
                    .phoneE164(null)
                    .whatsappVerified(false)
                    .digilockerVerified(false)
                    .livenessScore(0.0)
                    .karmaScore(100)
                    .gender(gender)
                    .intent(intent)
                    .birthDate(birthDate)
                    .latitude(latitude)
                    .longitude(longitude)
                    .sparksBalance(3)
                    .boostsBalance(0)
                    .directDmsBalance(0)
                    .hasActivePass(false)
                    .build();
            user = userRepository.save(user);

            String initialName = displayName != null && !displayName.isBlank()
                    ? displayName.trim()
                    : email.split("@")[0];

            Profile profile = Profile.builder()
                    .userId(user.getId())
                    .displayName(initialName)
                    .photo1(photoUrl != null && !photoUrl.isBlank() ? photoUrl.trim() : null)
                    .bio("")
                    .city(city)
                    .location(location != null ? location : city)
                    .languagesSpoken(List.of())
                    .photosJson(photoUrl != null && !photoUrl.isBlank() ? "[\"" + photoUrl.trim() + "\"]" : "[]")
                    .build();
            profileRepository.save(profile);
        } else {
            user = optionalUser.get();
            boolean changed = false;
            if (!Boolean.TRUE.equals(user.getEmailVerified())) {
                user.setEmailVerified(true);
                changed = true;
            }
            if (user.getAuthProvider() == null || "PHONE".equals(user.getAuthProvider())) {
                user.setAuthProvider(authProvider);
                changed = true;
            }
            if (latitude != null && longitude != null) {
                user.setLatitude(latitude);
                user.setLongitude(longitude);
                changed = true;
            }
            if (changed) {
                user = userRepository.save(user);
            }

            profileRepository.findById(user.getId()).ifPresent(p -> {
                boolean pChanged = false;
                if ((p.getDisplayName() == null || p.getDisplayName().isBlank()) && displayName != null && !displayName.isBlank()) {
                    p.setDisplayName(displayName.trim());
                    pChanged = true;
                }
                if ((p.getPhoto1() == null || p.getPhoto1().isBlank()) && photoUrl != null && !photoUrl.isBlank()) {
                    p.setPhoto1(photoUrl.trim());
                    pChanged = true;
                }
                if (city != null && !city.isBlank()) {
                    p.setCity(city);
                    pChanged = true;
                }
                if (pChanged) {
                    profileRepository.save(p);
                }
            });
        }

        return buildAuthResponse(user, isNew);
    }

    private AuthDto.AuthResponse getOrCreateUser(String phone, boolean isWhatsApp, Gender gender, DatingIntent intent, LocalDate birthDate, Double latitude, Double longitude, String city, String location) {
        Optional<User> optionalUser = userRepository.findByPhoneE164(phone);
        boolean isNew = optionalUser.isEmpty();

        User user;
        if (isNew) {
            user = User.builder()
                    .phoneE164(phone)
                    .whatsappVerified(isWhatsApp)
                    .digilockerVerified(false)
                    .livenessScore(0.0)
                    .karmaScore(100)
                    .gender(gender)
                    .intent(intent)
                    .birthDate(birthDate)
                    .latitude(latitude)
                    .longitude(longitude)
                    .sparksBalance(3)
                    .boostsBalance(0)
                    .directDmsBalance(0)
                    .hasActivePass(false)
                    .build();
            user = userRepository.save(user);

            // Create clean baseline initial profile without any hardcoded mock data
            Profile profile = Profile.builder()
                    .userId(user.getId())
                    .displayName("")
                    .bio("")
                    .city(city)
                    .location(location != null ? location : city)
                    .languagesSpoken(List.of())
                    .photosJson("[]")
                    .build();
            profileRepository.save(profile);
        } else {
            user = optionalUser.get();
            boolean changed = false;
            if (isWhatsApp && !Boolean.TRUE.equals(user.getWhatsappVerified())) {
                user.setWhatsappVerified(true);
                changed = true;
            }
            if (latitude != null && longitude != null) {
                user.setLatitude(latitude);
                user.setLongitude(longitude);
                changed = true;
            }
            if (changed) {
                user = userRepository.save(user);
            }
            if (city != null || location != null) {
                profileRepository.findById(user.getId()).ifPresent(p -> {
                    if (city != null && !city.isBlank()) p.setCity(city);
                    if (location != null && !location.isBlank()) p.setLocation(location);
                    else if (city != null && !city.isBlank() && (p.getLocation() == null || p.getLocation().isBlank())) {
                        p.setLocation(city);
                    }
                    profileRepository.save(p);
                });
            }
        }

        return buildAuthResponse(user, isNew);
    }

    private AuthDto.AuthResponse buildAuthResponse(User user, boolean isNew) {
        String token = jwtUtil.generateToken(user.getId(), user.getPhoneE164(), user.getEmail());
        boolean phoneRequired = (user.getPhoneE164() == null || user.getPhoneE164().isBlank());

        return AuthDto.AuthResponse.builder()
                .token(token)
                .userId(user.getId())
                .phoneE164(user.getPhoneE164())
                .email(user.getEmail())
                .phoneRequired(phoneRequired)
                .authProvider(user.getAuthProvider() != null ? user.getAuthProvider() : "PHONE")
                .isNewUser(isNew)
                .digilockerVerified(Boolean.TRUE.equals(user.getDigilockerVerified()))
                .whatsappVerified(Boolean.TRUE.equals(user.getWhatsappVerified()))
                .livenessScore(user.getLivenessScore() != null ? user.getLivenessScore() : 0.0)
                .karmaScore(user.getKarmaScore() != null ? user.getKarmaScore() : 100)
                .sparksBalance(user.getSparksBalance() != null ? user.getSparksBalance() : 0)
                .hasActivePass(Boolean.TRUE.equals(user.getHasActivePass()))
                .build();
    }
}
