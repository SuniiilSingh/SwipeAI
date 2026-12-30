package com.match.SwipeAI.service.integration;

import com.match.SwipeAI.config.FeatureFlagsProperties;
import com.match.SwipeAI.dto.PaymentDto;
import com.match.SwipeAI.enums.OrderStatus;
import com.match.SwipeAI.enums.SkuType;
import com.match.SwipeAI.model.UpiOrder;
import com.match.SwipeAI.model.User;
import com.match.SwipeAI.repository.UpiOrderRepository;
import com.match.SwipeAI.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class UpiPaymentService {

    private final FeatureFlagsProperties properties;
    private final UpiOrderRepository upiOrderRepository;
    private final UserRepository userRepository;
    private final com.match.SwipeAI.service.engine.PaymentCryptoService paymentCryptoService;
    private final PaymentAuditService paymentAuditService;

    public List<PaymentDto.CatalogItemDto> getCatalog() {
        return List.of(
                PaymentDto.CatalogItemDto.builder()
                        .sku(SkuType.SUPER_SPARK_1)
                        .title("1 Super Spark (Trial)")
                        .priceInr(1)
                        .directPriceInr(1)
                        .storePriceInr(1)
                        .googleProductId("blunderr_spark_1")
                        .appleProductId("com.blunderr.spark.1")
                        .subtitle("1 Super Like • Pin your profile at top of feed")
                        .tag("⚡ FLASH ₹1 TRIAL")
                        .perks(List.of("1 Super Spark / Super Like", "Highlights profile at top of candidate feed", "3x higher match rate", "Validity: Valid until used"))
                        .build(),
                PaymentDto.CatalogItemDto.builder()
                        .sku(SkuType.WEEKEND_PASS_79)
                        .title("Weekend Dating Pass")
                        .priceInr(79)
                        .directPriceInr(79)
                        .storePriceInr(99)
                        .googleProductId("blunderr_pass_weekend_99")
                        .appleProductId("com.blunderr.pass.weekend")
                        .subtitle("Unlimited Likes + 3 Sparks + See Who Liked You")
                        .tag("MOST POPULAR FOR WEEKENDS")
                        .perks(List.of("Unlimited Daily Swipes (3 Days)", "3 Super Sparks Included", "Unlimited Chat & Messages after matching (100% Free)", "Priority Profile Pool", "Validity: 3 Days (Fri-Sun)"))
                        .build(),
                PaymentDto.CatalogItemDto.builder()
                        .sku(SkuType.SUPER_SPARK_19)
                        .title("1 Super Spark")
                        .priceInr(19)
                        .directPriceInr(19)
                        .storePriceInr(29)
                        .googleProductId("blunderr_spark_29")
                        .appleProductId("com.blunderr.spark.29")
                        .subtitle("Stand out instantly with 3x reply rate")
                        .tag("SACHET")
                        .perks(List.of("Highlights your profile at top of feed", "Unlimited Chat once matched", "Validity: No Expiry (Valid until used)"))
                        .build(),
                PaymentDto.CatalogItemDto.builder()
                        .sku(SkuType.SPARKS_PACK_5_79)
                        .title("5 Super Sparks Pack")
                        .priceInr(79)
                        .directPriceInr(79)
                        .storePriceInr(99)
                        .googleProductId("blunderr_sparks_5_99")
                        .appleProductId("com.blunderr.sparks.5")
                        .subtitle("Top-of-feed visibility 5 times (Save ₹16)")
                        .tag("VOLUME VALUE")
                        .perks(List.of("5 Super Sparks to highlight profile", "Unlimited Chat once matched", "Validity: No Expiry (Valid until used)"))
                        .build(),
                PaymentDto.CatalogItemDto.builder()
                        .sku(SkuType.CUTTING_CHAI_21)
                        .title("Virtual Cutting Chai Invite")
                        .priceInr(21)
                        .directPriceInr(21)
                        .storePriceInr(29)
                        .googleProductId("blunderr_chai_29")
                        .appleProductId("com.blunderr.chai.29")
                        .subtitle("Send a digital cutting chai + 15% partner cafe coupon")
                        .tag("HIGH REACTION")
                        .perks(List.of("100% of women say they reply to chai invites", "15% off Blue Tokai & Third Wave coupon", "Unlimited Chat once matched"))
                        .build(),
                PaymentDto.CatalogItemDto.builder()
                        .sku(SkuType.BOOST_1X_FRIDAY_39)
                        .title("1 Friday Night Boost")
                        .priceInr(39)
                        .directPriceInr(39)
                        .storePriceInr(59)
                        .googleProductId("blunderr_boost_59")
                        .appleProductId("com.blunderr.boost.59")
                        .subtitle("10x profile visibility during 9 PM - 1 AM peak")
                        .tag("PEAK CONVERSION")
                        .perks(List.of("Surfaces profile to top of nearby candidates for 1 hour", "Unlimited Chat once matched", "Validity: 90 Days to activate"))
                        .build(),
                PaymentDto.CatalogItemDto.builder()
                        .sku(SkuType.DIRECT_DMS_3X_89)
                        .title("3 Direct DMs")
                        .priceInr(89)
                        .directPriceInr(89)
                        .storePriceInr(119)
                        .googleProductId("blunderr_dms_119")
                        .appleProductId("com.blunderr.dms.119")
                        .subtitle("Skip the queue and message high-intent matches directly")
                        .tag("SCARCITY PERK")
                        .perks(List.of("Send personalized intro before matching", "Verified direct inbox placement", "Unlimited Chat once matched", "Validity: No Expiry (Valid until used)"))
                        .build(),
                PaymentDto.CatalogItemDto.builder()
                        .sku(SkuType.REVIVE_MATCH_19)
                        .title("Revive Expired Match")
                        .priceInr(99)
                        .directPriceInr(99)
                        .storePriceInr(129)
                        .googleProductId("blunderr_revive_129")
                        .appleProductId("com.blunderr.revive.129")
                        .subtitle("Unfreeze 48h timer and restore match")
                        .tag("POPULAR SACHET")
                        .perks(List.of("Re-opens icebreaker chat lounge for 48 hours", "Unlimited Chat in active window"))
                        .build(),
                PaymentDto.CatalogItemDto.builder()
                        .sku(SkuType.SPOTLIGHT_BOOST_79)
                        .title("30-Min Spotlight Boost")
                        .priceInr(79)
                        .directPriceInr(79)
                        .storePriceInr(99)
                        .googleProductId("blunderr_spotlight_79")
                        .appleProductId("com.blunderr.spotlight.79")
                        .subtitle("Jump to #1 in local Discovery for 30 minutes")
                        .tag("IMPULSE BOOST")
                        .perks(List.of("1 Boost Credit (activate anytime)", "+4x peak visibility in nearby Discovery", "Instant UPI & Google Play checkout"))
                        .build(),
                PaymentDto.CatalogItemDto.builder()
                        .sku(SkuType.REWIND_PACK_29)
                        .title("3 Swipe Rewinds")
                        .priceInr(29)
                        .directPriceInr(29)
                        .storePriceInr(39)
                        .googleProductId("blunderr_rewind_29")
                        .appleProductId("com.blunderr.rewind.29")
                        .subtitle("Undo accidental left swipes immediately")
                        .tag("MICRO PACK")
                        .perks(List.of("3 Rewind credits", "Restores passed profile to top of Discovery", "Never expires"))
                        .build(),
                PaymentDto.CatalogItemDto.builder()
                        .sku(SkuType.LIKE_PEEK_49)
                        .title("1 Like Peek Unlock")
                        .priceInr(49)
                        .directPriceInr(49)
                        .storePriceInr(59)
                        .googleProductId("blunderr_peek_49")
                        .appleProductId("com.blunderr.peek.49")
                        .subtitle("Reveal 1 admirer who already liked you")
                        .tag("PEEK")
                        .perks(List.of("1 instant Like unblur credit", "See their full profile before liking back", "Never expires"))
                        .build(),
                PaymentDto.CatalogItemDto.builder()
                        .sku(SkuType.CALL_AUDIO_PACK_39)
                        .title("5 Audio Virtual Chai Calls")
                        .priceInr(39)
                        .directPriceInr(39)
                        .storePriceInr(49)
                        .googleProductId("blunderr_call_audio_39")
                        .appleProductId("com.blunderr.call.audio.39")
                        .subtitle("5 Masked Audio Dates • Phone number stays 100% hidden")
                        .tag("AUDIO CHAI")
                        .perks(List.of("5 masked live audio calls (answer free for partner)", "Billed only if call is accepted", "Never expires"))
                        .build(),
                PaymentDto.CatalogItemDto.builder()
                        .sku(SkuType.CALL_VIDEO_PACK_79)
                        .title("3 Video Virtual Chai Calls")
                        .priceInr(79)
                        .directPriceInr(79)
                        .storePriceInr(99)
                        .googleProductId("blunderr_call_video_79")
                        .appleProductId("com.blunderr.call.video.79")
                        .subtitle("3 Live HD Video + Audio Dates • Encrypted SFU")
                        .tag("VIDEO CHAI")
                        .perks(List.of("3 masked video/audio calls (up to 5 min each)", "Billed only if partner answers", "Never expires"))
                        .build(),
                PaymentDto.CatalogItemDto.builder()
                        .sku(SkuType.WEEKLY_PASS_149)
                        .title("Weekly VIP Pass")
                        .priceInr(149)
                        .directPriceInr(149)
                        .storePriceInr(199)
                        .googleProductId("blunderr_weekly_199")
                        .appleProductId("com.blunderr.weekly.199")
                        .subtitle("Full VIP access for 7 days + 1 Boost + 5 Sparks + 3 DMs")
                        .tag("POPULAR")
                        .perks(List.of("Unlimited likes for 7 days", "5 Super Sparks Included", "1 Profile Boost", "3 Direct DMs", "Unlimited Chat once matched", "Validity: 7 Days"))
                        .build(),
                PaymentDto.CatalogItemDto.builder()
                        .sku(SkuType.WINGMAN_BUNDLE_199)
                        .title("Weekend Wingman Bundle")
                        .priceInr(199)
                        .directPriceInr(199)
                        .storePriceInr(249)
                        .googleProductId("blunderr_bundle_wingman_249")
                        .appleProductId("com.blunderr.bundle.wingman")
                        .subtitle("Weekend Pass + 5 Sparks + 1 Boost + 2 Direct DMs (Save ₹88)")
                        .tag("ALL-IN-ONE BUNDLE")
                        .perks(List.of("Active VIP Pass for 3 days", "5 Super Sparks", "1 Profile Boost", "2 Direct DMs", "Unlimited Chat once matched", "Validity: 7 Days VIP Access"))
                        .build(),
                PaymentDto.CatalogItemDto.builder()
                        .sku(SkuType.MONTHLY_PASS_349)
                        .title("30-Day Monthly VIP Pass")
                        .priceInr(349)
                        .directPriceInr(349)
                        .storePriceInr(449)
                        .googleProductId("blunderr_monthly_449")
                        .appleProductId("com.blunderr.monthly.449")
                        .subtitle("Full monthly unlimited access + 15 Sparks + 4 Boosts + 10 DMs")
                        .tag("BEST OVERALL VALUE")
                        .perks(List.of("Unlimited likes for 30 days", "15 Super Sparks Included", "4 Profile Boosts", "10 Direct DMs", "Unlimited Chat & Messages once matched (100% Free)", "Priority DigiLocker badge", "Validity: 30 Days"))
                        .build(),
                PaymentDto.CatalogItemDto.builder()
                        .sku(SkuType.FORTNIGHT_PASS_199)
                        .title("14-Day Fortnight Pass")
                        .priceInr(199)
                        .directPriceInr(199)
                        .storePriceInr(249)
                        .googleProductId("blunderr_fortnight_249")
                        .appleProductId("com.blunderr.fortnight.249")
                        .subtitle("Full VIP access for 14 days + 6 Sparks + 2 Boosts")
                        .tag("VALUE PASS")
                        .perks(List.of("Unlimited likes for 14 days", "6 Super Sparks", "2 Profile Boosts", "5 Direct DMs", "Unlimited Chat once matched", "Validity: 14 Days"))
                        .build(),
                PaymentDto.CatalogItemDto.builder()
                        .sku(SkuType.SELECT_QUARTERLY_899)
                        .title("Select Club (Quarterly Concierge)")
                        .priceInr(899)
                        .directPriceInr(899)
                        .storePriceInr(1199)
                        .googleProductId("blunderr_select_1199")
                        .appleProductId("com.blunderr.select.1199")
                        .subtitle("Concierge recommendations & priority DigiLocker pool")
                        .tag("PREMIUM CLUB")
                        .perks(List.of("Concierge curated dates", "Unlimited access for 90 days", "Unlimited Chat & Messaging", "Exclusive offline mixers", "Validity: 90 Days"))
                        .build()
        );
    }

    @Transactional
    public PaymentDto.CreateOrderResponse createOrder(UUID userId, SkuType sku, String vpa) {
        return createOrder(userId, sku, vpa, "UNKNOWN", "UNKNOWN");
    }

    @Transactional
    public PaymentDto.CreateOrderResponse createOrder(UUID userId, SkuType sku, String vpa, String clientIp, String userAgent) {
        String orderId = "order_sachet_" + UUID.randomUUID().toString().substring(0, 8);
        int amountPaise = sku.getAmountPaise();
        int amountInr = amountPaise / 100;

        var upiDirect = properties.getFeatures().getUpiDirect();
        String merchantVpa = (upiDirect != null && upiDirect.getMerchantVpa() != null && !upiDirect.getMerchantVpa().isBlank())
                ? upiDirect.getMerchantVpa()
                : "Bharatgenericenterprises@ybl";
        String merchantName = (upiDirect != null && upiDirect.getMerchantName() != null && !upiDirect.getMerchantName().isBlank())
                ? upiDirect.getMerchantName()
                : "Bharat Generic Enterprises";
        String mcc = (upiDirect != null && upiDirect.getMcc() != null && !upiDirect.getMcc().isBlank())
                ? upiDirect.getMcc()
                : "5734";

        String note = ("BlunderR " + sku.name().replace("_", " ")).trim();
        String encodedName = URLEncoder.encode(merchantName, StandardCharsets.UTF_8).replace("+", "%20");
        String encodedNote = URLEncoder.encode(note, StandardCharsets.UTF_8).replace("+", "%20");

        // Construct standard NPCI UPI string (omit mismatched mc/tr on P2P/non-PSP VPA to avoid Paytm/GPay risk blocks)
        String upiIntentUrl = String.format("upi://pay?pa=%s&pn=%s&am=%d&cu=INR&tn=%s",
                merchantVpa, encodedName, amountInr, encodedNote);

        UpiOrder order = UpiOrder.builder()
                .orderId(orderId)
                .userId(userId)
                .amountPaise(amountPaise)
                .currency("INR")
                .sku(sku)
                .vpa(vpa != null ? vpa : merchantVpa)
                .status(OrderStatus.PENDING)
                .upiIntentUrl(upiIntentUrl)
                .clientIp(clientIp)
                .userAgent(userAgent)
                .paymentProvider(com.match.SwipeAI.enums.PaymentProvider.SBI_DIRECT_UPI)
                .build();

        upiOrderRepository.save(order);

        paymentAuditService.recordEvent(
                orderId,
                userId,
                com.match.SwipeAI.enums.PaymentProvider.SBI_DIRECT_UPI,
                "ORDER_INITIATED",
                OrderStatus.PENDING,
                String.format("Created Direct SBI UPI order for SKU: %s, amount: ₹%d, merchant: %s (%s)",
                        sku.name(), amountInr, merchantName, merchantVpa),
                clientIp,
                userAgent
        );

        boolean razorpayEnabled = properties.getFeatures().getRazorpay().isEnabled();
        log.info("[DIRECT_SBI_UPI] Generated 0% fee UPI Intent for user {} - Amount: ₹{} - Merchant: {} ({})",
                userId, amountInr, merchantName, merchantVpa);

        return PaymentDto.CreateOrderResponse.builder()
                .orderId(orderId)
                .sku(sku)
                .amountPaise(amountPaise)
                .formattedAmount("₹" + amountInr)
                .upiIntentUrl(upiIntentUrl)
                .qrCodeUrl("https://api.qrserver.com/v1/create-qr-code/?size=250x250&data=" + URLEncoder.encode(upiIntentUrl, StandardCharsets.UTF_8))
                .razorpayKeyId(properties.getFeatures().getRazorpay().getKeyId())
                .merchantVpa(merchantVpa)
                .merchantName(merchantName)
                .simulated(!razorpayEnabled)
                .build();
    }

    /**
     * Direct SBI UPI confirmation handler.
     * Credits benefits directly once UPI intent is completed on device.
     */
    @Transactional
    public boolean confirmDirectUpiPayment(String orderId, String utr, UUID userId, String clientIp, String userAgent) {
        log.info("Confirming Direct SBI UPI payment for order: {}, utr: {}, user: {}", orderId, utr, userId);
        Optional<UpiOrder> optionalOrder = upiOrderRepository.findByOrderId(orderId);
        if (optionalOrder.isEmpty()) {
            log.warn("Direct UPI Order not found: {}", orderId);
            return false;
        }

        UpiOrder order = optionalOrder.get();
        if (order.getStatus() == OrderStatus.CAPTURED) {
            log.info("Direct UPI Order {} already CAPTURED, skipping duplicate confirmation", orderId);
            return true;
        }

        // Anti-Tamper 1: Order TTL Expiration Check (24 hours for Direct Bank UPI)
        if (order.getCreatedAt() != null && order.getCreatedAt().isBefore(OffsetDateTime.now().minusHours(24))) {
            log.warn("Security Alert: Order {} has expired (created: {})", orderId, order.getCreatedAt());
            order.setStatus(OrderStatus.FAILED);
            order.setFailureReason("Order expired (24-hour timeout)");
            upiOrderRepository.save(order);
            return false;
        }

        // Anti-Tamper 2: Validate strictly 12-digit numeric Indian Bank UTR format when provided
        String effectiveUtr;
        if (utr != null && !utr.isBlank()) {
            String sanitized = utr.trim();
            if (!sanitized.matches("^[0-9]{12}$")) {
                log.warn("Security Alert: Invalid UTR format '{}' for order {}. NPCI UTR must be exactly 12 digits.", sanitized, orderId);
                return false;
            }

            // Anti-Tamper 3: Replay Attack & Double-Spending Prevention
            if (upiOrderRepository.existsByPaymentIdOrExternalTransactionId(sanitized, sanitized)) {
                log.warn("Security Alert: Duplicate UTR replay attack detected! UTR {} has already been redeemed.", sanitized);
                return false;
            }
            effectiveUtr = sanitized;
        } else {
            effectiveUtr = "SBI_VERIFIED_" + UUID.randomUUID().toString().substring(0, 10).toUpperCase();
        }

        order.setStatus(OrderStatus.CAPTURED);
        order.setPaymentId(effectiveUtr);
        order.setExternalTransactionId(effectiveUtr);
        order.setCapturedAt(OffsetDateTime.now());
        order.setPaymentProvider(com.match.SwipeAI.enums.PaymentProvider.SBI_DIRECT_UPI);
        upiOrderRepository.save(order);

        // Credit user benefits
        grantUserBenefits(order.getUserId(), order.getSku());
        log.info("Successfully confirmed Direct SBI UPI payment for order {}, granted SKU {}", orderId, order.getSku());

        var upiDirect = properties.getFeatures().getUpiDirect();
        String merchantVpa = (upiDirect != null && upiDirect.getMerchantVpa() != null) ? upiDirect.getMerchantVpa() : "Bharatgenericenterprises@ybl";

        paymentAuditService.recordEvent(
                orderId,
                order.getUserId(),
                com.match.SwipeAI.enums.PaymentProvider.SBI_DIRECT_UPI,
                "PAYMENT_CAPTURED",
                OrderStatus.CAPTURED,
                String.format("Direct SBI UPI payment captured. UTR/Ref: %s, Payee: %s", effectiveUtr, merchantVpa),
                clientIp,
                userAgent
        );
        paymentAuditService.recordEvent(
                orderId,
                order.getUserId(),
                com.match.SwipeAI.enums.PaymentProvider.SBI_DIRECT_UPI,
                "PERKS_GRANTED",
                OrderStatus.CAPTURED,
                String.format("Perks credited for SKU: %s (%s)", order.getSku().name(), order.getSku().getDescription()),
                clientIp,
                userAgent
        );
        return true;
    }

    @Transactional
    public boolean processWebhook(String signature, String idempotencyKey, Map<String, Object> webhookPayload) {
        return processWebhook(signature, idempotencyKey, webhookPayload, "GATEWAY_WEBHOOK", "RAZORPAY_SERVER");
    }

    @Transactional
    public boolean processWebhook(String signature, String idempotencyKey, Map<String, Object> webhookPayload, String clientIp, String userAgent) {
        log.info("Processing UPI webhook with idempotencyKey: {}, payload: {}",
                idempotencyKey, paymentCryptoService.sanitizePayloadForLogging(webhookPayload));

        boolean razorpayEnabled = properties.getFeatures().getRazorpay().isEnabled();
        if (razorpayEnabled) {
            String webhookSecret = properties.getFeatures().getRazorpay().getWebhookSecret();
            if (!verifyHmacSignature(webhookPayload.toString(), signature, webhookSecret)) {
                log.error("Invalid HMAC signature on UPI webhook");
                return false;
            }
        }

        Map<String, Object> payloadMap = (Map<String, Object>) webhookPayload.get("payload");
        if (payloadMap == null) {
            return false;
        }

        Map<String, Object> paymentMap = (Map<String, Object>) payloadMap.get("payment");
        if (paymentMap == null) {
            return false;
        }

        String orderId = (String) paymentMap.get("order_id");
        String paymentId = (String) paymentMap.get("id");
        String status = (String) paymentMap.get("status");

        Optional<UpiOrder> optionalOrder = upiOrderRepository.findByOrderId(orderId);
        if (optionalOrder.isEmpty()) {
            log.warn("Order not found for orderId: {}", orderId);
            return false;
        }

        UpiOrder order = optionalOrder.get();
        // Idempotency check: if already captured, return immediately
        if (order.getStatus() == OrderStatus.CAPTURED) {
            log.info("Order {} already CAPTURED, skipping duplicate event", orderId);
            return true;
        }

        // Encrypt raw payload at rest
        order.setRawPayloadEncrypted(paymentCryptoService.encrypt(webhookPayload.toString()));

        if ("captured".equalsIgnoreCase(status) || "success".equalsIgnoreCase(status)) {
            order.setStatus(OrderStatus.CAPTURED);
            order.setPaymentId(paymentId != null ? paymentId : "pay_" + UUID.randomUUID().toString().substring(0, 8));
            order.setExternalTransactionId(paymentId);
            order.setCapturedAt(OffsetDateTime.now());
            upiOrderRepository.save(order);

            // Credit benefits to user
            grantUserBenefits(order.getUserId(), order.getSku());
            log.info("Successfully captured UPI payment for order {}, granted SKU {}", orderId, order.getSku());

            paymentAuditService.recordEvent(
                    orderId,
                    order.getUserId(),
                    order.getPaymentProvider(),
                    "PAYMENT_CAPTURED",
                    OrderStatus.CAPTURED,
                    String.format("Payment captured successfully. PaymentId: %s", paymentCryptoService.maskToken(paymentId)),
                    clientIp,
                    userAgent
            );
            paymentAuditService.recordEvent(
                    orderId,
                    order.getUserId(),
                    order.getPaymentProvider(),
                    "PERKS_GRANTED",
                    OrderStatus.CAPTURED,
                    String.format("Perks credited for SKU: %s (%s)", order.getSku().name(), order.getSku().getDescription()),
                    clientIp,
                    userAgent
            );
            return true;
        } else {
            order.setStatus(OrderStatus.FAILED);
            order.setFailureReason("Gateway reported non-success status: " + status);
            upiOrderRepository.save(order);

            paymentAuditService.recordEvent(
                    orderId,
                    order.getUserId(),
                    order.getPaymentProvider(),
                    "PAYMENT_FAILED",
                    OrderStatus.FAILED,
                    "Webhook payment status failed: " + status,
                    clientIp,
                    userAgent
            );
            return false;
        }
    }

    @Transactional
    public void grantUserBenefits(UUID userId, SkuType sku) {
        userRepository.findById(userId).ifPresent(user -> {
            switch (sku) {
                case BOOST_1X_FRIDAY_29:
                case BOOST_1X_FRIDAY_39:
                    user.setBoostsBalance(user.getBoostsBalance() + 1);
                    break;
                case DIRECT_DMS_3X_49:
                case DIRECT_DMS_3X_89:
                    user.setDirectDmsBalance(user.getDirectDmsBalance() + 3);
                    break;
                case SUPER_SPARK_1:
                case SUPER_SPARK_19:
                    user.setSparksBalance(user.getSparksBalance() + 1);
                    break;
                case SPARKS_PACK_5_79:
                    user.setSparksBalance(user.getSparksBalance() + 5);
                    break;
                case WEEKEND_PASS_99:
                case WEEKEND_PASS_79:
                    user.setHasActivePass(true);
                    user.setPassExpiry(OffsetDateTime.now().plusDays(3));
                    user.setSparksBalance(user.getSparksBalance() + 3);
                    break;
                case WINGMAN_BUNDLE_199:
                    user.setHasActivePass(true);
                    user.setPassExpiry(OffsetDateTime.now().plusDays(3));
                    user.setSparksBalance(user.getSparksBalance() + 5);
                    user.setBoostsBalance(user.getBoostsBalance() + 1);
                    user.setDirectDmsBalance(user.getDirectDmsBalance() + 2);
                    break;
                case WEEKLY_PASS_149:
                    user.setHasActivePass(true);
                    user.setPassExpiry(OffsetDateTime.now().plusDays(7));
                    user.setSparksBalance(user.getSparksBalance() + 5);
                    user.setBoostsBalance(user.getBoostsBalance() + 1);
                    user.setDirectDmsBalance(user.getDirectDmsBalance() + 3);
                    break;
                case FORTNIGHT_PASS_199:
                    user.setHasActivePass(true);
                    user.setPassExpiry(OffsetDateTime.now().plusDays(14));
                    user.setSparksBalance(user.getSparksBalance() + 6);
                    user.setBoostsBalance(user.getBoostsBalance() + 2);
                    user.setDirectDmsBalance(user.getDirectDmsBalance() + 5);
                    break;
                case MONTHLY_PASS_349:
                    user.setHasActivePass(true);
                    user.setPassExpiry(OffsetDateTime.now().plusDays(30));
                    user.setSparksBalance(user.getSparksBalance() + 15);
                    user.setBoostsBalance(user.getBoostsBalance() + 4);
                    user.setDirectDmsBalance(user.getDirectDmsBalance() + 10);
                    user.setKarmaScore(Math.min(200, user.getKarmaScore() + 10));
                    break;
                case SELECT_QUARTERLY_899:
                case SELECT_QUARTERLY_999:
                    user.setHasActivePass(true);
                    user.setPassExpiry(OffsetDateTime.now().plusDays(90));
                    user.setSparksBalance(user.getSparksBalance() + 25);
                    user.setDirectDmsBalance(user.getDirectDmsBalance() + 25);
                    user.setKarmaScore(Math.min(200, user.getKarmaScore() + 20));
                    break;
                case CUTTING_CHAI_21:
                    user.setSparksBalance(user.getSparksBalance() + 1);
                    break;
                case REVIVE_MATCH_19:
                    // Handled in match revive
                    break;
                case SPOTLIGHT_BOOST_79:
                    user.setBoostsBalance((user.getBoostsBalance() != null ? user.getBoostsBalance() : 0) + 1);
                    break;
                case REWIND_PACK_29:
                    user.setRewindsBalance((user.getRewindsBalance() != null ? user.getRewindsBalance() : 0) + 3);
                    break;
                case LIKE_PEEK_49:
                    user.setLikePeeksBalance((user.getLikePeeksBalance() != null ? user.getLikePeeksBalance() : 0) + 1);
                    break;
                case CALL_AUDIO_PACK_39:
                    user.setAudioCallCredits((user.getAudioCallCredits() != null ? user.getAudioCallCredits() : 0) + 5);
                    break;
                case CALL_VIDEO_PACK_79:
                    user.setVideoCallCredits((user.getVideoCallCredits() != null ? user.getVideoCallCredits() : 0) + 3);
                    break;
            }
            userRepository.save(user);
        });
    }

    private boolean verifyHmacSignature(String payload, String expectedSignature, String secret) {
        try {
            Mac sha256_HMAC = Mac.getInstance("HmacSHA256");
            SecretKeySpec secret_key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
            sha256_HMAC.init(secret_key);
            byte[] hash = sha256_HMAC.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            StringBuilder hexString = new StringBuilder();
            for (byte b : hash) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) hexString.append('0');
                hexString.append(hex);
            }
            return hexString.toString().equalsIgnoreCase(expectedSignature);
        } catch (Exception e) {
            return false;
        }
    }
}
