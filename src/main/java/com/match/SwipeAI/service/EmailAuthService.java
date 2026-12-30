package com.match.SwipeAI.service;

import jakarta.annotation.PostConstruct;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Service to manage Email OTP dispatch, transactional SMTP delivery,
 * and time-decay verification cache.
 */
@Slf4j
@Service
public class EmailAuthService {

    private static final Pattern EMAIL_REGEX = Pattern.compile("^[A-Za-z0-9]+([._%+-][A-Za-z0-9]+)*@[A-Za-z0-9]+([.-][A-Za-z0-9]+)*\\.[A-Za-z]{2,}$");
    private static final long OTP_VALIDITY_SECONDS = 5 * 60; // 5 minutes

    @Value("${smtp.host:}")
    private String smtpHost;

    @Value("${smtp.port:587}")
    private int smtpPort;

    @Value("${smtp.username:}")
    private String smtpUsername;

    @Value("${smtp.password:}")
    private String smtpPassword;

    @Value("${smtp.from:auth@blunderr.in}")
    private String smtpFrom;

    @Autowired(required = false)
    private JdbcTemplate jdbcTemplate;

    private volatile String lastSmtpError = null;

    private final SecureRandom secureRandom = new SecureRandom();
    private final Map<String, OtpEntry> otpCache = new ConcurrentHashMap<>();

    private record OtpEntry(String code, Instant expiresAt, int attempts) {}

    @PostConstruct
    public void loadPersistedConfig() {
        if (jdbcTemplate == null) return;
        try {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList("SELECT key, value FROM system_settings WHERE key LIKE 'smtp_%'");
            for (Map<String, Object> r : rows) {
                String k = (String) r.get("key");
                String v = (String) r.get("value");
                if (v == null) continue;
                switch (k) {
                    case "smtp_host" -> { if (!v.isBlank()) this.smtpHost = v; }
                    case "smtp_port" -> { try { this.smtpPort = Integer.parseInt(v); } catch (Exception ignored) {} }
                    case "smtp_username" -> { if (!v.isBlank()) this.smtpUsername = v; }
                    case "smtp_password" -> { if (!v.isBlank()) this.smtpPassword = v; }
                    case "smtp_from" -> { if (!v.isBlank()) this.smtpFrom = v; }
                }
            }
            if (isSmtpConfigured()) {
                log.info("[EMAIL AUTH SERVICE] Restored persistent SMTP config: host={}, port={}, user={}, from={}",
                        this.smtpHost, this.smtpPort, this.smtpUsername, this.smtpFrom);
            }
        } catch (Exception e) {
            log.debug("No persistent system_settings loaded: {}", e.getMessage());
        }
    }

    public synchronized void updateSmtpConfig(String host, int port, String username, String password, String from) {
        if (host != null) this.smtpHost = host.trim();
        if (port > 0) this.smtpPort = port;
        if (username != null) this.smtpUsername = username.trim();
        if (password != null && !password.isBlank()) this.smtpPassword = password.trim();
        if (from != null && !from.isBlank()) this.smtpFrom = from.trim();
        this.lastSmtpError = null;

        if (jdbcTemplate != null) {
            try {
                saveSetting("smtp_host", this.smtpHost);
                saveSetting("smtp_port", String.valueOf(this.smtpPort));
                saveSetting("smtp_username", this.smtpUsername);
                if (password != null && !password.isBlank()) {
                    saveSetting("smtp_password", this.smtpPassword);
                }
                saveSetting("smtp_from", this.smtpFrom);
            } catch (Exception e) {
                log.warn("Failed to persist SMTP settings to DB: {}", e.getMessage());
            }
        }

        log.info("[EMAIL AUTH SERVICE] SMTP config updated & persisted: host={}, port={}, user={}, from={}",
                this.smtpHost, this.smtpPort, this.smtpUsername, this.smtpFrom);
    }

    private void saveSetting(String key, String val) {
        if (val == null) return;
        jdbcTemplate.update(
                "INSERT INTO system_settings (key, value, updated_at) VALUES (?, ?, CURRENT_TIMESTAMP) " +
                "ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value, updated_at = CURRENT_TIMESTAMP",
                key, val
        );
    }

    public boolean isSmtpConfigured() {
        return smtpHost != null && !smtpHost.isBlank() && smtpUsername != null && !smtpUsername.isBlank();
    }

    public String getSmtpHost() { return smtpHost; }
    public int getSmtpPort() { return smtpPort; }
    public String getSmtpUsername() { return smtpUsername; }
    public String getSmtpFrom() { return smtpFrom; }
    public String getLastSmtpError() { return lastSmtpError; }

    public static String normalizeEmail(String email) {
        if (email == null) return "";
        return email.trim().toLowerCase();
    }

    public static boolean isValidEmail(String email) {
        if (email == null || email.isBlank()) return false;
        return EMAIL_REGEX.matcher(email.trim()).matches();
    }

    /**
     * Dispatches a 6-digit verification code to the target email.
     *
     * @param targetEmail Email address to receive the verification OTP.
     * @return Dispatched OTP (or confirmation status)
     */
    public String sendOtp(String targetEmail) {
        String cleanEmail = normalizeEmail(targetEmail);
        if (!isValidEmail(cleanEmail)) {
            throw new IllegalArgumentException("Please enter a valid email address (e.g. name@example.com).");
        }

        // Generate 6-digit OTP
        int codeInt = 100000 + secureRandom.nextInt(900000);
        String otp = String.valueOf(codeInt);

        Instant expiresAt = Instant.now().plusSeconds(OTP_VALIDITY_SECONDS);
        otpCache.put(cleanEmail, new OtpEntry(otp, expiresAt, 0));

        boolean smtpReady = smtpHost != null && !smtpHost.isBlank() && smtpUsername != null && !smtpUsername.isBlank();
        if (smtpReady) {
            try {
                JavaMailSenderImpl mailSender = new JavaMailSenderImpl();
                mailSender.setHost(smtpHost.trim());
                mailSender.setPort(smtpPort > 0 ? smtpPort : 587);
                mailSender.setUsername(smtpUsername.trim());
                mailSender.setPassword(smtpPassword != null ? smtpPassword.trim() : "");

                Properties props = mailSender.getJavaMailProperties();
                props.put("mail.transport.protocol", "smtp");
                props.put("mail.smtp.auth", "true");
                props.put("mail.smtp.starttls.enable", "true");
                props.put("mail.smtp.ssl.trust", "*");
                props.put("mail.smtp.connectiontimeout", "8000");
                props.put("mail.smtp.timeout", "8000");
                props.put("mail.debug", "true");

                MimeMessage message = mailSender.createMimeMessage();
                MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
                helper.setFrom(smtpFrom.isBlank() ? "support@blunderr.in" : smtpFrom, "BlunderЯ Dating");
                helper.setTo(cleanEmail);
                helper.setSubject("Your BlunderЯ Verification Code: " + otp);

                String htmlContent = """
                    <div style="background-color:#090A0F;color:#ffffff;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,Helvetica,Arial,sans-serif;padding:38px 24px;border-radius:22px;max-width:480px;margin:0 auto;border:1px solid #1E2235;">
                        <div style="text-align:center;margin-bottom:26px;">
                            <span style="font-size:36px;line-height:1;">🔥</span>
                            <div style="margin-top:10px;line-height:1.1;">
                                <span style="color:#FAF7F2;font-size:28px;font-weight:900;letter-spacing:-0.5px;font-family:-apple-system,BlinkMacSystemFont,'Helvetica Neue',Arial,sans-serif;">BLUNDER</span><span style="color:#FF385C;font-size:28px;font-weight:900;font-family:-apple-system,BlinkMacSystemFont,'Helvetica Neue',Arial,sans-serif;margin-left:1px;">&#1071;</span>
                            </div>
                            <p style="color:#94A3B8;font-size:12px;font-weight:600;letter-spacing:0.8px;text-transform:uppercase;margin-top:8px;">Ultra-Private Vedic Chemistry & Dating</p>
                        </div>
                        <div style="background:linear-gradient(180deg,#131625 0%%,#0E101B 100%%);border-radius:16px;padding:26px 20px;text-align:center;border:1px solid #282D42;">
                            <p style="color:#CBD5E1;font-size:14px;font-weight:600;margin:0 0 16px 0;">Here is your single-use verification code:</p>
                            <div style="font-size:38px;font-weight:900;letter-spacing:8px;color:#FCD34D;font-family:'Courier New',Consolas,monospace;padding:12px 20px;background:#06080E;border-radius:12px;display:inline-block;border:1px solid rgba(245,158,11,0.35);">
                                %s
                            </div>
                            <p style="color:#64748B;font-size:12px;font-weight:500;margin:18px 0 0 0;">
                                This code will expire in <b style="color:#E2E8F0;">5 minutes</b>. Do not share it with anyone.
                            </p>
                        </div>
                        <p style="color:#475569;font-size:11px;text-align:center;margin-top:24px;line-height:1.6;">
                            If you did not request this verification code, you can safely ignore this email.<br/>
                            Secured by Shadow Shield™ & Vedic Astrology Engine • <a href="https://blunderr.in" style="color:#94A3B8;text-decoration:none;">Blunder&#1071;.in</a>
                        </p>
                    </div>
                """.formatted(otp);

                helper.setText(htmlContent, true);
                mailSender.send(message);
                lastSmtpError = null;
                log.info("[EMAIL OTP DELIVERED] Successfully dispatched OTP to {}", cleanEmail);
            } catch (Exception e) {
                Throwable cause = e.getCause() != null ? e.getCause() : e;
                lastSmtpError = cause.getMessage() != null ? cause.getMessage() : e.getMessage();
                log.warn("[EMAIL OTP SMTP FAILED] Error sending email via SMTP to {}: {}. Cause: {}", 
                        cleanEmail, e.getMessage(), cause.getMessage(), e);
            }
        } else {
            log.info("[EMAIL OTP SIMULATED] SMTP not configured. OTP for {}: {} (Valid 5 mins)", cleanEmail, otp);
        }

        return "OTP_SENT";
    }

    /**
     * Verifies user submitted 6-digit code against cache.
     *
     * @param targetEmail User's email
     * @param enteredOtp Code entered by user
     * @return true if valid and not expired
     */
    public enum VerifyResult {
        SUCCESS,
        EXPIRED,
        INVALID,
        NOT_FOUND,
        TOO_MANY_ATTEMPTS
    }

    /**
     * Verifies user submitted 6-digit code against cache with strict 5-minute time decay.
     *
     * @param targetEmail User's email
     * @param enteredOtp Code entered by user
     * @return VerifyResult indicating SUCCESS, EXPIRED, INVALID, or TOO_MANY_ATTEMPTS
     */
    public VerifyResult verifyOtpResult(String targetEmail, String enteredOtp) {
        if (enteredOtp == null || enteredOtp.isBlank()) return VerifyResult.INVALID;
        String cleanEmail = normalizeEmail(targetEmail);
        String cleanOtp = enteredOtp.trim();

        OtpEntry entry = otpCache.get(cleanEmail);
        if (entry == null) {
            log.warn("[EMAIL OTP REJECTED] No active OTP session for {}", cleanEmail);
            return VerifyResult.NOT_FOUND;
        }

        // STRICT 5-MINUTE EXPIRY ENFORCEMENT
        if (Instant.now().isAfter(entry.expiresAt())) {
            log.warn("[EMAIL OTP EXPIRED] OTP for {} expired at {} (Current: {})", cleanEmail, entry.expiresAt(), Instant.now());
            otpCache.remove(cleanEmail);
            return VerifyResult.EXPIRED;
        }

        if (entry.code().equals(cleanOtp)) {
            log.info("[EMAIL OTP APPROVED] Successfully verified OTP for {}", cleanEmail);
            otpCache.remove(cleanEmail);
            return VerifyResult.SUCCESS;
        }

        // Increment attempts (Max 5 attempts before session invalidation)
        int attempts = entry.attempts() + 1;
        if (attempts >= 5) {
            log.warn("[EMAIL OTP LOCKOUT] Too many failed attempts for {}. Removing session.", cleanEmail);
            otpCache.remove(cleanEmail);
            return VerifyResult.TOO_MANY_ATTEMPTS;
        } else {
            otpCache.put(cleanEmail, new OtpEntry(entry.code(), entry.expiresAt(), attempts));
        }

        return VerifyResult.INVALID;
    }

    /**
     * Legacy boolean check - strictly returns false if expired or invalid.
     */
    public boolean verifyOtp(String targetEmail, String enteredOtp) {
        return verifyOtpResult(targetEmail, enteredOtp) == VerifyResult.SUCCESS;
    }
}
