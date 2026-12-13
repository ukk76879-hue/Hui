# Astra 2.3.11 redesign handoff

Give the redesign assistant **Astra-2.3.11-Source.zip**. The project inside is complete through version code 241. It includes all changes from 2.3.9 through 2.3.11. No patches need applying. The separate signed APK shows the current behavior. Keep it as a baseline.

## Suggested prompt

> Redesign the existing Astra Kotlin and Jetpack Compose app using my design brief. Open astra-native and work in place. Preserve data, package identity, navigation, accessibility, settings and behavior. Keep Shield and timer services intact. Use the preview flavor for visual review. Return the complete updated project, a summary of changes and test results. Leave release signing to the owner.

## Where to edit

Open the extracted astra-native folder in Android Studio. The main code is under app/src/main/java/com/grit/app/nativepreview. Despite its name this directory is shared by both flavors.

- MainActivity.kt selects the theme and screens. ui/AstraShell.kt owns navigation, header, dock, and the full-screen particle effect.
- ui/AstraTokens.kt, AstraEnv.kt, Glass.kt, AstraIcons.kt and Components.kt define colors, type, surfaces and controls. Assets and fonts are in app/src/main/res.
- screens/TodayScreen.kt owns the task buttons and repeat pulse. screens/Journey.kt draws the walker, landscape and checkpoints. CommitmentScreens.kt handles the creation form and details.
- screens/ProgressScreen.kt, TimerScreen.kt and SettingsScreens.kt cover the other main views. Search for ShieldScreen to locate the Shield UI.
- data/AstraStore.kt, Logic.kt, Model.kt and data/db contain persistent state, tracking and Room migration. Keep both Room schemas. Shield enforcement and NotchRingService are in the parent com/grit/app package.

## Build and test separately

Use JDK 17 for Gradle and have JDK 21 discoverable for tests. Install Android SDK platform 36 and Build Tools 35.0.0. Configure ANDROID_HOME or a local sdk.dir. The wrapper downloads Gradle 8.13. The first build needs network access for dependencies. On Windows use gradlew.bat.

Run these from astra-native, one command at a time.

~~~sh
chmod +x gradlew
./gradlew :app:assemblePreviewDebug
./gradlew :app:testProductionDebugUnitTest
./gradlew :app:testPreviewDebugUnitTest
~~~

The preview APK is app/build/outputs/apk/preview/debug/app-preview-debug.apk. Its package com.grit.app.nativepreview installs alongside production. Regression tests live in app/src/test. Optional legacy storage check from parity/ uses npm install --no-save --no-package-lock fake-indexeddb@6.2.9 followed by TZ=UTC node migration-test.js.

## Behavior to check after redesign

- Duration opens first. Only one journey is visible. Switching changes both the journey and tasks. Duration advances on individual timer targets.
- Create a Completion commitment for ten times per day. Each tap adds one step, gives immediate button feedback and displays one colorful celebration. Keep the button available until 10/10. Undo removes one step. Reopening preserves progress without replaying particles. Verify daily reset, reduced motion and dark mode.
- Check timers, reminders, Shield blocking, remaining-time bar and background recovery on a phone. Automated tests use Robolectric and cannot confirm behavior in live third-party apps.

## Owner release checklist

Keep com.grit.app and set a versionCode above 241 for the next update. Supply SIGN_KEYSTORE, SIGN_KEYSTORE_PASS, SIGN_KEY_ALIAS and SIGN_KEY_PASS only in the owner's trusted build environment. The private signing key and passwords are excluded. Without the release key the project falls back to debug signing, which cannot update this installation.

Run ./gradlew :app:assembleProductionRelease separately. The APK is app/build/outputs/apk/production/release/app-production-release.apk. Check it with apksigner verify --print-certs and compare its certificate with Astra-2.3.11-Verification.txt before distributing.
