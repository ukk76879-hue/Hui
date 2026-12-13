# Astra 2.3.11 — Baseline record

Recorded 2026-12-13 before any visual change. Source: `ukk76879-hue/Hui` @ `999d171` (`main`), `Astra-2.3.11-Source.zip` extracted read-only to `/projects/sandbox/audit/astra-native`. No application source, dependency or test was modified.

## 1. Baseline results

| Check | Command | Result |
|---|---|---|
| Preview build | `:app:assemblePreviewDebug` | BUILD SUCCESSFUL (1m 55s). APK `com.grit.app.nativepreview` 2.3.11-preview (241) |
| Production unit tests | `:app:testProductionDebugUnitTest` | 43 tests · 43 passed · 0 failed · 0 skipped |
| Preview unit tests | `:app:testPreviewDebugUnitTest` | 43 tests · 43 passed · 0 failed · 0 skipped |
| Lint | `:app:lintPreviewDebug` | Passed (abortOnError=true). 0 errors, 30 warnings |
| Shipped APK hash | `sha256sum` | `19d17ad3…5aba`, matches Verification.txt |
| Shipped APK identity | `aapt2`, `apksigner` | `com.grit.app` 241, cert SHA-256 `6838b82e…3ad4`, matches Verification.txt |

Per-class test results (identical in both flavors): AppRegressionTest 1, CheckInFeedbackTest 2, InteractionTest 2, LogicParityTest 6, NativeServicesParityTest 26, RepeatedCompletionTest 3, TimesUpScreenTest 3.

## 2. Existing failures and warnings

No failing build, test or lint check.

- Kotlin warnings: deprecated `quadraticBezierTo` (Journey.kt:79-81, 106-107; AstraScaffold.kt:87-88), unnecessary `!!` (Logic.kt:202), always-true condition (Logic.kt:221), redundant conversion (ProgressScreen.kt:99).
- Lint warnings (30): GradleDependency 10, UseKtx 5, ModifierParameter 4, NewerVersionAvailable 3, and one each of AndroidGradlePluginVersion, DataExtractionRules, ModifierFactoryExtensionFunction, OldTargetApi, RtlHardcoded, StaticFieldLeak, UnsafeProtectedBroadcastReceiver, ViewConstructor.

Pre-existing defects found by code review (not yet confirmed at runtime):

- Fonts below 12sp throughout (9sp pills, 10sp checkpoints/legend, 11sp labels, eyebrows, errors).
- Touch targets below 48dp: shared token 44dp, switch 46×26dp with non-clickable row, delete 38dp, segmented pills, detail back link.
- TalkBack reads raw enum names (`NOT_STARTED`) on calendar days and progress bars.
- Timer clock live region announces every second.
- Timer does not scroll; Today's fixed upper area may squeeze the list in landscape.
- No error handling on commitment delete and timer pause/resume/stop.
- Hard-coded colors outside tokens: Journey landscape, calendar, Shield, scrims, focus pill (`NotchRingService`), app-limit bar (`LimitLine`).
- Glass `resolve()` checks API 31 while its KDoc states lens needs API 33.
- TimesUpActivity ignores reduced motion and uses the cached theme.
- Exact alarms silently fall back to inexact when the permission is not granted (Reminders.kt:132); no UI explains this.
- Only Latin font subsets bundled.
- Unused: compact Progress layout, LayoutOptions, Lite glass mode, Control/Card/Sheet glass roles, `cssLinearGradientStops`.

## 3. Functional inventory

Screens and routes: Launch overlay · Loading · Welcome (name) · Today (`today`) with Duration/Completion journey and task cards · Timer (`timer`) · Commitments (`commitments`) · New commitment (`new-commitment`) · Commitment detail (`commitments/{id}`) with history calendar and day detail · Progress (`progress`) · Shield (`shield`) with Reels/Shorts blockers and daily app limits · Settings (`settings`) · Time's up activity.

Shell: fixed header (wordmark, theme toggle, settings), 4-tab floating nav (Today, Commitments, Progress, Shield), New-commitment FAB on Commitments, toast, full-screen confetti, saveable back stack (max 50), system Back pops then exits from Today, keyboard hides nav/FAB.

Behaviors: Duration and Completion tracking, repeated check-ins (n/N) with undo, check-in pulse and confetti, single running timer, pause/resume/stop with confirmation, daily reset hour, reminders (sound, vibration, frequency 1–5 h, test send, boot restore), focus pill overlay, Reels/Shorts blocking, per-app daily limits with warnings and Time's up screen, legacy and WebView data import, Room v1→v2 migration.

Settings persisted: `app.theme` (light/dark = Daylight/Deep), `app.notificationsEnabled`, `app.hasOnboarded`, `app.reminderSound`, `app.reminderVibration`, `app.reminderFrequency`, `app.dailyResetHour`; appearance `haptics`, `glassEnabled` (motion and celebration forced true); progress `period` (7/14/30), `graph`, `height`; `grit_user_name`, `grit_theme_cache`.

Permission-dependent states: notifications (default/granted/denied), overlay (focus pill), accessibility service (blockers, limits), usage access (limits), exact alarms (silent fallback).

Test-locked UI contracts: exact texts and roles listed in AppRegressionTest, RepeatedCompletionTest, CheckInFeedbackTest, TimesUpScreenTest; uppercase labels "NOT STARTED", "IN PROGRESS", "FLOWING", "COMPLETION", "CONSISTENCY", "APPEARANCE", "DISTRACTION BLOCKERS"; mixed-case tab labels "Today", "Commitments", "Progress", "Shield", "Duration", "Completion"; check-in scale pulse (smaller at +48 ms, restored ±1 px by ~350 ms); `check-in-confetti` tag visible ~350 ms, gone by ~2.5 s, absent on undo and reduced motion; 2 s launch hold.

## 4. Environmental limitations

- No physical device, no emulator (no KVM). All UI verification is Robolectric (JVM) only.
- Cannot verify: Shield blocking inside live Instagram/YouTube, focus pill overlay, notifications and exact alarms, haptics, background/boot recovery, real frame timing, Kyant backdrop blur rendering on a GPU.
- Screenshots: Roborazzi harness added in Step 0 (see STEP-0-REPORT.md). Robolectric rendering only; Glass Effect cannot be rendered on.
- Release signing key not available; release builds cannot be verified as updates.
- Toolchain (outside workspace): `/root/.cache/astra-tools` — JDK 17.0.21, JDK 21.0.13, Android SDK platform 36, build-tools 35.0.0, Gradle 8.13. Load with `. /root/.cache/astra-tools/env.sh`, then `./gradlew $GARGS <task>`.
