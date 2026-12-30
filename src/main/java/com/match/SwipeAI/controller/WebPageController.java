package com.match.SwipeAI.controller;

import com.match.SwipeAI.model.FriendVouch;
import com.match.SwipeAI.model.Profile;
import com.match.SwipeAI.model.SafeDateSession;
import com.match.SwipeAI.service.ProfileService;
import com.match.SwipeAI.service.SafeDateService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StreamUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * REST Controller serving public static legal web pages (Terms, Privacy Policy, EULA, Delete Account)
 * and live SafeDate guardian tracking pages directly as UTF-8 HTML with zero view engine dependencies.
 */
@RestController
@RequiredArgsConstructor
public class WebPageController {

    private final SafeDateService safeDateService;
    private final ProfileService profileService;

    private ResponseEntity<String> renderStaticHtml(String filename) {
        try {
            ClassPathResource resource = new ClassPathResource("static/" + filename);
            if (!resource.exists()) {
                return ResponseEntity.notFound().build();
            }
            String content = StreamUtils.copyToString(resource.getInputStream(), StandardCharsets.UTF_8);
            return ResponseEntity.ok()
                    .contentType(MediaType.TEXT_HTML)
                    .body(content);
        } catch (IOException e) {
            return ResponseEntity.internalServerError().body("Error loading page");
        }
    }

    @GetMapping({"/terms", "/terms.html", "/eula", "/terms-of-service"})
    public ResponseEntity<String> terms() {
        return renderStaticHtml("terms.html");
    }

    @GetMapping({"/privacy", "/privacy.html", "/privacy-policy"})
    public ResponseEntity<String> privacy() {
        return renderStaticHtml("privacy.html");
    }

    @GetMapping({"/delete-account", "/delete-account.html", "/data-deletion"})
    public ResponseEntity<String> deleteAccount() {
        return renderStaticHtml("delete-account.html");
    }

    @GetMapping({"/safety", "/safety.html", "/community-guidelines", "/zero-tolerance", "/safety-rules"})
    public ResponseEntity<String> safety() {
        return renderStaticHtml("safety.html");
    }

    @GetMapping({"/sos/live/{token}"})
    public ResponseEntity<String> safeDateGuardianPage(@PathVariable String token) {
        SafeDateSession session = safeDateService.findByToken(token);
        if (session == null) {
            return ResponseEntity.ok()
                    .contentType(MediaType.TEXT_HTML)
                    .body("<html><body style='background:#08080e;color:#f3f5fc;font-family:sans-serif;padding:32px;text-align:center;'><h2>BlunderR SafeDate Tracker</h2><p>Session expired or not found.</p></body></html>");
        }
        String status = session.getStatus() != null ? session.getStatus() : "ACTIVE";
        String color = "SAFE".equals(status) ? "#10b981" : ("SOS_TRIGGERED".equals(status) ? "#ef4444" : "#f59e0b");
        String title = "SAFE".equals(status) ? "Marked Safe" : ("SOS_TRIGGERED".equals(status) ? "SOS ALERT TRIGGERED" : "Active SafeDate Check-In");
        String cafe = HtmlUtils.htmlEscape(session.getCafeName() != null ? session.getCafeName() : "Verified SafeDate Spot");
        String addr = HtmlUtils.htmlEscape(session.getCafeAddress() != null ? session.getCafeAddress() : "");
        String exp = HtmlUtils.htmlEscape(session.getExpiresAt() != null ? session.getExpiresAt().toString() : "");
        String html = """
                <!DOCTYPE html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'>
                <title>BlunderR SafeDate Live Status</title></head>
                <body style='margin:0;background:#08080e;color:#f3f5fc;font-family:-apple-system,BlinkMacSystemFont,sans-serif;padding:24px;'>
                <div style='max-width:440px;margin:20px auto;background:#121524;border:1px solid rgba(255,255,255,0.12);border-radius:20px;padding:22px;'>
                  <div style='display:inline-block;padding:5px 12px;border-radius:999px;font-size:12px;font-weight:800;background:%s22;color:%s;border:1px solid %s;'>%s</div>
                  <h2 style='margin:12px 0 6px;'>%s</h2>
                  <p style='color:#94a3b8;font-size:14px;margin:0 0 14px;'>%s</p>
                  <div style='background:#0b0e18;border-radius:12px;padding:12px;font-size:13px;'>
                    <div><strong>Session:</strong> %s</div>
                    <div><strong>Check-In Deadline:</strong> %s</div>
                  </div>
                </div></body></html>
                """.formatted(color, color, color, title, cafe, addr, HtmlUtils.htmlEscape(session.getTrackingSessionId()), exp);
        return ResponseEntity.ok().contentType(MediaType.TEXT_HTML).body(html);
    }

    @GetMapping({"/vouch/{token}"})
    public ResponseEntity<String> viewFriendVouchForm(@PathVariable String token) {
        Profile target = profileService.findProfileByVouchToken(token);
        if (target == null) {
            return ResponseEntity.ok()
                    .contentType(MediaType.TEXT_HTML)
                    .body("<html><body style='background:#08080e;color:#f3f5fc;font-family:sans-serif;padding:32px;text-align:center;'><h2>BlunderR Friend Vouch</h2><p>This invite link is invalid or expired.</p></body></html>");
        }
        String targetName = HtmlUtils.htmlEscape(target.getDisplayName() != null ? target.getDisplayName() : "your friend");
        String safeToken = HtmlUtils.htmlEscape(token);
        String html = """
                <!DOCTYPE html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'>
                <title>Vouch for %s on BlunderR</title></head>
                <body style='margin:0;background:#08080e;color:#f3f5fc;font-family:-apple-system,BlinkMacSystemFont,sans-serif;padding:20px;'>
                <div style='max-width:460px;margin:16px auto;background:#121524;border:1px solid rgba(255,56,92,0.3);border-radius:20px;padding:22px;'>
                  <div style='color:#ff385c;font-size:12px;font-weight:800;letter-spacing:1px;text-transform:uppercase;'>BlunderR Wingman Vouch</div>
                  <h2 style='margin:8px 0 6px;'>Vouch for %s 💬</h2>
                  <p style='color:#94a3b8;font-size:13.5px;line-height:1.5;margin:0 0 18px;'>Help potential matches trust the real %s! Pick a vibe &amp; drop a short 1-line endorsement (takes 15 seconds, no app download needed).</p>
                  <form method='POST' action='/vouch/%s'>
                    <label style='display:block;font-size:12px;font-weight:700;color:#cbd5e1;margin-bottom:6px;'>Your First Name *</label>
                    <input name='authorName' required maxlength='50' placeholder='e.g. Kabir' style='width:100%%;box-sizing:border-box;padding:12px;border-radius:12px;border:1px solid #262b3d;background:#0b0e18;color:#fff;margin-bottom:14px;font-size:14px;'/>
                    <label style='display:block;font-size:12px;font-weight:700;color:#cbd5e1;margin-bottom:6px;'>How do you know them?</label>
                    <select name='relationshipTag' style='width:100%%;box-sizing:border-box;padding:12px;border-radius:12px;border:1px solid #262b3d;background:#0b0e18;color:#fff;margin-bottom:14px;font-size:14px;'>
                      <option value='Close Friend'>Close Friend</option>
                      <option value='College Friend'>College / Alumni Friend</option>
                      <option value='Flatmate'>Flatmate</option>
                      <option value='Colleague'>Work Colleague</option>
                      <option value='Sibling'>Sibling / Cousin</option>
                    </select>
                    <label style='display:block;font-size:12px;font-weight:700;color:#cbd5e1;margin-bottom:6px;'>Pick Their Best Superpower</label>
                    <select name='vouchTag' style='width:100%%;box-sizing:border-box;padding:12px;border-radius:12px;border:1px solid #262b3d;background:#0b0e18;color:#fff;margin-bottom:14px;font-size:14px;'>
                      <option value='Zero Drama 🛡️'>Zero Drama 🛡️</option>
                      <option value='Best Food Recs 🍜'>Best Food &amp; Cafe Recs 🍜</option>
                      <option value='Secretly Hilarious 😂'>Secretly Hilarious 😂</option>
                      <option value='Golden Retriever Energy 🐶'>Golden Retriever Energy 🐶</option>
                      <option value='Always Shows Up ⏰'>Always Shows Up ⏰</option>
                    </select>
                    <label style='display:block;font-size:12px;font-weight:700;color:#cbd5e1;margin-bottom:6px;'>1-Line Endorsement (max 140 chars) *</label>
                    <textarea name='quote' required minlength='8' maxlength='140' rows='3' placeholder='e.g. Honestly the funniest person at brunch and actually keeps plans!' style='width:100%%;box-sizing:border-box;padding:12px;border-radius:12px;border:1px solid #262b3d;background:#0b0e18;color:#fff;margin-bottom:18px;font-size:14px;'></textarea>
                    <button type='submit' style='width:100%%;padding:14px;border:none;border-radius:14px;background:#ff385c;color:#fff;font-size:15px;font-weight:800;cursor:pointer;'>Post Wingman Vouch ✨</button>
                  </form>
                </div></body></html>
                """.formatted(targetName, targetName, targetName, safeToken);
        return ResponseEntity.ok().contentType(MediaType.TEXT_HTML).body(html);
    }

    @PostMapping(value = {"/vouch/{token}"}, consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ResponseEntity<String> submitFriendVouchForm(
            @PathVariable String token,
            @RequestParam String authorName,
            @RequestParam(required = false) String relationshipTag,
            @RequestParam(required = false) String vouchTag,
            @RequestParam String quote) {
        try {
            FriendVouch saved = profileService.submitPublicVouch(token, authorName, relationshipTag, vouchTag, quote);
            String html = """
                    <!DOCTYPE html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'>
                    <title>Vouch Posted!</title></head>
                    <body style='margin:0;background:#08080e;color:#f3f5fc;font-family:-apple-system,BlinkMacSystemFont,sans-serif;padding:24px;text-align:center;'>
                    <div style='max-width:420px;margin:40px auto;background:#121524;border:1px solid #10b981;border-radius:20px;padding:26px;'>
                      <div style='font-size:40px;'>🎉</div>
                      <h2 style='margin:10px 0;'>Wingman Vouch Live!</h2>
                      <p style='color:#cbd5e1;font-size:14px;line-height:1.5;'>Thanks <strong>%s</strong>! Your badge (<strong>%s</strong>) is now pinned on their BlunderR dating profile.</p>
                      <a href='https://blunderr.in' style='display:inline-block;margin-top:14px;padding:10px 18px;border-radius:12px;background:#ff385c;color:#fff;text-decoration:none;font-weight:800;'>Explore BlunderR →</a>
                    </div></body></html>
                    """.formatted(HtmlUtils.htmlEscape(saved.getAuthorName()), HtmlUtils.htmlEscape(saved.getVouchTag()));
            return ResponseEntity.ok().contentType(MediaType.TEXT_HTML).body(html);
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest()
                    .contentType(MediaType.TEXT_HTML)
                    .body("<html><body style='background:#08080e;color:#fca5a5;font-family:sans-serif;padding:32px;text-align:center;'><h3>Could Not Post Vouch</h3><p>" + HtmlUtils.htmlEscape(ex.getMessage()) + "</p></body></html>");
        }
    }

    @GetMapping({"/"})
    public ResponseEntity<String> index() {
        return renderStaticHtml("index.html");
    }
}
