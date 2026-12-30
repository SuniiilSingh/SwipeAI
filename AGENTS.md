# AGENTS.md — BlunderR Backend (`SwipeAI`)

This repository is the backend API, biometric microservice, and marketing website for **BlunderR** (`com.blunderr.dating`, `https://blunderr.in`, API `https://api.blunderr.in`).
The companion React Native / Expo client lives at `../SwipeAIApp`.

---

## Tech Stack
- **Backend:** Java 21, Spring Boot `4.1.1` (`build.gradle`), Gradle wrapper (`./gradlew`)
- **Database:** PostgreSQL 16 + PostGIS in production; H2 in-memory database in automated tests
- **Security & Crypto:** Spring Security + JWT (`io.jsonwebtoken:jjwt` `0.12.6`), AES-256-GCM message & payment encryption (`ChatCryptoService`, `PaymentCryptoService`), salted SHA-256 contact/domain privacy (`ShadowShieldService`)
- **Biometrics Service:** Python FastAPI service in `facematch-service/` (7-zone cranial invariant face verification & liveness checks)
- **Realtime & Media:** WebSockets (`WebSocketConfig`), LiveKit (`livekit.yaml`, `LiveKitCallingService`), Cloudflare R2 (`R2StorageService`)
- **Infra & Web:** `docker-compose.prod.yml`, `nginx/conf.d/app.conf`, static website under `website/` and `src/main/resources/static/`

---

## Build, Run & Verification Commands

```bash
# Compile Java sources
./gradlew compileJava

# Run the full test suite cleanly (uses H2 test profile)
./gradlew test --rerun-tasks

# Run a targeted integration test class
./gradlew test --tests "com.match.SwipeAI.RecommendationEngineIntegrationTests"
./gradlew test --tests "com.match.SwipeAI.FeaturesWave2IntegrationTests"

# Run Spring Boot locally on port 8080 (requires PostgreSQL env vars)
./gradlew bootRun
```

> Always run `./gradlew test --rerun-tasks` (or relevant test classes + `./gradlew compileJava`) after backend changes.

---

## Codebase Map (`src/main/java/com/match/SwipeAI/`)

- `controller/` — REST endpoints (all versioned under `/v1/*` except `/api/images` alias and `WebPageController`):
  - `/v1/auth` (`AuthController`), `/v1/profiles` (`ProfileController`), `/v1/profiles/desire` (`DesireProfileController`)
  - `/v1/discovery` (`DiscoveryController`), `/v1/matches` (`MatchController`), `/v1/chat` (`ChatController`)
  - `/v1/calling` (`CallingController`), `/v1/kyc` (`KycController`), `/api/images` & `/v1/images` (`ImageUploadController`)
  - `/v1/payments` (`PaymentsController`), `/v1/safe-date` (`SafeDateController`), `/v1/privacy/shadow-shield` (`ShadowShieldController`)
  - `/v1/notifications` (`NotificationController`), `/v1/astrology` (`AstrologyController`), `/v1/support` (`SupportController`), `/v1/admin` (`AdminController`), `/v1/system` (`SystemController`)
- `service/` & `service/engine/`:
  - Discovery & compatibility: `DiscoveryService`, `RecommendationService`, `RecommendationScoringEngine`, `MultiObjectiveMatchEngine`, `MutualChemistrySparksEngine`, `CosmicChemistryEngine`, `MatchKarmaService`, `IcebreakerEngine`
  - Core product & safety: `AuthService`, `EmailAuthService`, `ProfileService`, `MatchService`, `ChatService`, `SafeDateService`, `NotificationSchedulerService`, `SupportService`, `ShadowShieldService`
- `service/integration/`:
  - `LivenessService`, `FaceMatchService`, `LiveKitCallingService`, `UpiPaymentService`, `IapVerificationService`, `CashfreePaymentService`, `DigiLockerKycService`, `AiWingmanService`, `OtpService`, `PushNotificationService`, `R2StorageService`
- `model/`, `dto/`, `repository/`, `enums/`, `config/`, `security/`, `aspect/`
- `src/test/java/com/match/SwipeAI/`:
  - `SwipeAiApplicationTests`, `SwipeAiFullCrudIntegrationTests`, `SwipeAiProdProfileTests`
  - `FeaturesWave2IntegrationTests`, `RecommendationEngineIntegrationTests`
  - `ChatCryptoServiceTest`, `PaymentCryptoServiceTest`, `PaymentTrackingAspectTest`, `service/KycVerificationHardeningTest`

---

## Integration & Feature Flag Notes
Check `src/main/resources/application.yaml`, `application-prod.yaml`, and `FeatureFlagsProperties.java` before assuming external providers are live:
- `DigiLockerKycService` (`FEATURE_DIGILOCKER_ENABLED: false`) currently simulates ZK sessions when disabled.
- `AiWingmanService` falls back to a local heuristic Hinglish generator when OpenAI is disabled.
- Secondary SMS OTP (`FEATURE_SECONDARY_OTP_ENABLED: false`, `SECONDARY_OTP_PROVIDER: mock`) and `LiveKitCallingService` have simulated/mock branches when disabled.
- Keep `RecommendationService` internal to discovery ranking unless UI changes are explicitly requested in `../SwipeAIApp`.

---

## Website & Policy Assets
- Static site pages live in `website/` (mirrored/served with `src/main/resources/static/`), including SEO landing pages (`dating-in-bangalore.html`, `dating-in-mumbai.html`, `dating-in-delhi.html`, etc.) and mandatory Google Play / App Store compliance pages (`child-safety.html`, `delete-account.html`, `privacy.html`, `terms.html`, `safety.html`).
- Keep `sitemap.xml` and `robots.txt` updated across both `website/` and `src/main/resources/static/` when adding pages.
- Do not include model/celebrity photos in `website/images/campaign_2027/` creatives.

---

## Security & Git Hygiene
- **Never commit** `.env*`, `.instagram_session.json`, private keys, or database dumps.
- Any API DTO or route changes must stay synchronized with `../SwipeAIApp/src/types/index.ts` and `../SwipeAIApp/src/services/api.ts`.
