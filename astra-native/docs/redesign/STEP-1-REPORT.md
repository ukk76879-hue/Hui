# Step 1 — Ethereal Optical design foundation

Additive only. No existing screen, component, preference, service, schema or test was modified.

## Added

| File | Content |
|---|---|
| `ui/optical/OpticalTheme.kt` | Daylight and Deep palettes, semantic and permission colours, status → colour + shape cue, type scale, spacing / radius / stroke / touch / motion tokens |
| `ui/optical/OpticalForms.kt` | Sphere, cropped lens, diffused field, refracted ellipse, arch column, orbit trajectory, orbital marker, local glow, grain |
| `ui/optical/OpticalAnnotations.kt` | Bounding box, index mark, annotation pill, tick ruler, boxed readout, edge caption, linear and ring progress |
| `res/font/martian_mono_variable.ttf`, `res/font/instrument_serif_italic.ttf`, `licenses/` | Latin-subset OFL fonts (83 KB + 55 KB) |
| `src/preview/.../showcase/OpticalShowcase.kt`, `src/preview/AndroidManifest.xml` | Preview-flavor showcase activity: no launcher entry, not linked from the app, absent from the production APK |
| `src/testPreview/.../OpticalShowcaseScreenshots.kt` | Showcase captures: 11 sections × Daylight/Deep × 360, 411, 600 dp and 360 dp at font 1.3 |
| `screenshots/step1/` | 88 showcase images + 8 contact sheets |
| `screenshots/compare.py` | Pixel comparison of two screenshot sets |

Build change (test-only): screenshot runs are never treated as up to date, because images are written outside Gradle's tracked outputs.

## Rendering

Layered gradient brushes cached per size and theme (`drawWithCache` / `drawBehind`). No runtime blur, no AGSL, no continuous animation, so API 26+ and Robolectric render the same path. Grain is a 128 px noise tile generated once and clipped to optical forms only. All forms clear semantics (decorative).

Not used, by decision: quarter-resolution baking (gradients were already smooth; no measurable need) and AGSL shaders (not renderable in Robolectric, API 33+ only).

## Verification

| Check | Result |
|---|---|
| `:app:assemblePreviewDebug`, `:app:assembleProductionDebug` | BUILD SUCCESSFUL |
| `:app:testProductionDebugUnitTest` | 43 / 43 passed, 0 skipped |
| `:app:testPreviewDebugUnitTest` | 43 / 43 passed, 0 skipped |
| `:app:lintPreviewDebug` | 0 errors, 30 warnings (same as baseline; none in new files) |
| App screenshots re-captured (360 images) vs Step 0 baseline | 360 / 360 pixel-identical |
| Production APK | 0 showcase classes, 0 Roborazzi classes; launcher entry unchanged |
| Preview APK | Showcase activity exported without launcher category |
| Disabled text contrast | Daylight 3.2:1, Deep 3.2:1 |

Open the showcase on a device with the preview APK installed:
`adb shell am start -n com.grit.app.nativepreview/com.grit.app.nativepreview.showcase.OpticalShowcaseActivity --ez dark true` (omit `--ez dark true` for Daylight).

## Not verified (device only)

- Real-device rendering of gradients (banding, dithering), grain visibility and variable-font axes (Martian Mono width).
- Frame cost and battery: estimated negligible (static draws, no animation loops); not profiled.
- Glass Effect on: unchanged in Step 1 and still unrenderable in Robolectric.
- The showcase launch via adb.

## Findings for later steps

- Bottom-nav label "Commitments" wraps at font scale 1.3 on 360 dp in the nav specimen, matching the baseline clipping. The nav restyle (Step 3) needs a fit strategy (smaller label, icon-only fallback or two-line allowance) — decision needed then.
- Fraunces is still used by every existing screen; removal waits until screens no longer reference it.
- Glass decision (keep subtle blur, drop lens distortion and colour fringing) applies in Step 3 when the header and nav are restyled.
