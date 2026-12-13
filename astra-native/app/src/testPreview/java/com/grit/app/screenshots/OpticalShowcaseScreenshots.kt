package com.grit.app.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.grit.app.nativepreview.showcase.ShowcaseSections
import com.grit.app.nativepreview.ui.optical.opticalColors
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Captures every Ethereal Optical showcase section on its own (preview flavor only).
 * Opt-in like the app screenshots: `-Pscreenshots=<set>` writes to `screenshots/<set>/showcase-*`.
 * Windows are tall so each section is captured at full height.
 */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class ShowcaseShots(private val size: String, private val fontScale: Float = 1f) {
    @get:Rule val rule = createComposeRule()

    @Test fun captureSections() {
        if (fontScale != 1f) RuntimeEnvironment.setFontScale(fontScale)
        val density = ApplicationProvider.getApplicationContext<Application>().resources.displayMetrics.density
        val options = RoborazziOptions(recordOptions = RoborazziOptions.RecordOptions(resizeScale = (1.5 / density).coerceAtMost(1.0)))
        val root = File(System.getProperty("astra.screenshots.dir") ?: "build/astra-screenshots")
        val index = mutableIntStateOf(0); val dark = androidx.compose.runtime.mutableStateOf(false)
        rule.setContent {
            val c = opticalColors(dark.value)
            Box(Modifier.fillMaxWidth().background(c.canvas).testTag("section")) { ShowcaseSections[index.intValue].second(c) }
        }
        for (d in listOf(false, true)) for (i in ShowcaseSections.indices) {
            dark.value = d; index.intValue = i; rule.waitForIdle()
            val dir = File(root, "showcase-$size-${if (d) "deep" else "daylight"}").apply { mkdirs() }
            rule.onNodeWithTag("section").captureRoboImage(File(dir, "%02d-%s.png".format(i + 1, ShowcaseSections[i].first)).path, options)
        }
    }
}

@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "w411dp-h1800dp-xxhdpi")
class ShowcasePhone411 : ShowcaseShots("phone411")
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "w360dp-h1800dp-xxhdpi")
class ShowcaseCompact360 : ShowcaseShots("compact360")
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "w360dp-h2200dp-xxhdpi")
class ShowcaseFont130 : ShowcaseShots("compact360-font130", 1.3f)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "w600dp-h1800dp-xhdpi")
class ShowcaseTablet600 : ShowcaseShots("tablet600")
