# Step 0 — Baseline checkpoint and screenshot harness

Branch `redesign/optical`. No production code, business logic, schema, service, user data or production dependency was changed. The 86 existing tests were not modified.

## Commits

| Commit | Content |
|---|---|
| `1513d10` | Unchanged Astra 2.3.11 source, extracted verbatim from `Astra-2.3.11-Source.zip` (77 files, verified identical with `diff -r`) |
| Step 0 commit | Test-only screenshot harness, baseline screenshots, this report |

## Changed files

| File | Change |
|---|---|
| `app/build.gradle.kts` | `testImplementation` Roborazzi 1.82.0 (`roborazzi`, `roborazzi-compose`). Screenshot classes excluded from regular test runs; included only with `-Pscreenshots=<set>`, which also sets record mode, hardware pixel-copy rendering, a 3 GB test heap and the output folder. |
| `app/src/test/java/com/grit/app/screenshots/AstraScreenshots.kt` | New. Drives the real app through its screens and states and records full-window screenshots. |
| `screenshots/contact_sheet.py` | New. Builds one labelled overview image per configuration (needs Pillow). |
| `screenshots/baseline/` | New. 360 baseline screenshots (64 MB) and 10 contact sheets in `_sheets/`. |
| `docs/redesign/BASELINE.md`, `docs/redesign/STEP-0-REPORT.md` | New. Baseline record and this report. |

Roborazzi is not packaged: `apkanalyzer dex packages` on the preview APK finds 7,099 `com.grit.app` entries and 0 Roborazzi entries.

## Build and test results (with Step 0 changes)

| Check | Result |
|---|---|
| `:app:assemblePreviewDebug` | BUILD SUCCESSFUL |
| `:app:testProductionDebugUnitTest` | 43 tests · 43 passed · 0 failed · 0 skipped (no screenshot classes run) |
| `:app:testPreviewDebugUnitTest` | 43 tests · 43 passed · 0 failed · 0 skipped (no screenshot classes run) |
| `:app:lintPreviewDebug` | Passed · 0 errors · 30 warnings (unchanged from baseline) |
| Screenshot capture, 11 classes | All passed |

## Screenshot matrix

Run: `./gradlew :app:testPreviewDebugUnitTest -Pscreenshots=baseline` then `python screenshots/contact_sheet.py screenshots/baseline`. Images are normalised to 1.5 px per dp.

| Folder | Qualifiers | Images |
|---|---|---|
| `phone411-daylight`, `phone411-deep` | 411×914 dp, xxhdpi | 38 each (includes `00-loading`) |
| `compact360-daylight`, `compact360-deep` | 360×800 dp | 37 each |
| `compact360-font130-daylight`, `-deep` | 360×800 dp, font scale 1.3 | 37 each |
| `tablet600-daylight`, `tablet600-deep` | 600×960 dp, xhdpi | 37 each |
| `landscape914-daylight`, `-deep` | 914×411 dp, landscape | 31 each (timer and error states skipped, see findings) |

States captured per configuration: launch (mid-animation), welcome (empty and with name), Today empty, Commitments empty, Progress empty, Shield with permissions missing, Shield app limits empty, Settings with each accordion open, new-commitment form and validation error, creation toast, Today Duration and Completion populated, check-in pulse (+48 ms) and confetti (+398 ms), Today with timer running, Timer running / paused / stop confirmation / empty ("Still water"), Today error, Commitments list and delete confirmation, commitment detail and selected day, Progress summary / chart / filter sheet / filtered, Shield app picker / limit editor / limit card, Time's up.

Harness limitations:
- Glass Effect is captured **off** in every set. Robolectric's native Skia cannot compile the Kyant lens shader (`cannot swizzle value of type 'shader'`). The default glass-on header and nav must be checked on a device.
- Dates come from the real clock (captured Sun, Dec 13, 2026), so date labels change between runs.
- The `01-launch` image in Deep sets shows the Daylight overlay. The harness can only set the theme after the store loads; a real device with Deep saved shows the Deep overlay. Device check required.
- Mid-animation images (pulse, confetti, toast) depend on the test clock and are approximate frames.
- Navigation in the harness uses semantic click actions, not touch, because content scrolled under the floating nav otherwise receives the tap on the tab.

## Baseline findings from the screenshots

Observed in Robolectric; confirm on a device before treating as defects.

1. **Landscape Today hides the task list.** At 914×411 dp the header, journey card and task tabs fill the screen; the task list has no visible height. Robolectric never reaches idle after switching to the Duration tab here, so timer screenshots are skipped in landscape.
2. **Landscape forms and Shield sit under the floating nav.** New-commitment fields and Shield cards are covered by the bottom nav.
3. **Font scale 1.3 at 360 dp:**
   - Bottom-nav labels are clipped ("Commitm…", "Progress" cut at the bottom).
   - The fourth empty-state step ("04 Repeat") is pushed off-screen.
   - Commitment percentage column ellipsises ("2…", "1…").
   - "LAST 7 SCHEDULED DAYS" and "RECORDED VS TARGET" overlap on Progress.
   - "Delete per…" button text truncated on commitment detail.
   - New-commitment Cancel / Start Commitment and "+ Add app limit" sit partly under the nav.
4. **Shield blocker switches render on** in a fresh install while the accessibility service is off (the "Not blocking" warning is shown). Not yet investigated whether this default is intended.
5. **Confetti is multicolour** (confirmed visual identity to be replaced in Step 12 as approved).

Earlier code-review findings remain in `BASELINE.md` section 2.

## Features requiring physical Android device testing

- Glass Effect on (default): header and nav backdrop blur, lens, Android 12 vs 13+ behaviour.
- Launch overlay in Deep theme from a cold start.
- Shield: Reels and Shorts blocking inside live Instagram and YouTube; accessibility-service enable flow.
- App limits: usage access grant, warnings, Time's up screen appearing over a real app, daily reset.
- Focus pill overlay (`NotchRingService`): display-over-apps permission, drag, cutout placement.
- App-limit progress bar overlay (`LimitLine`).
- Reminders: notification permission prompt (Android 13+), exact vs inexact alarms, sound, vibration, boot restore.
- Timer: background running, process death and recovery, notification state.
- Haptics, system "Remove animations", real frame timing of journey, confetti and Progress chart.
- Font rendering of Fraunces and Inter variable weights, landscape and large-font layouts on real screens.
- Update install over the existing `com.grit.app` (release key required, owner only).
