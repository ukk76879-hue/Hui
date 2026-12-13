package com.grit.app.nativepreview.ui.optical

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.grit.app.nativepreview.R
import com.grit.app.nativepreview.data.DayStatus

/*
 * Ethereal Optical design foundation (Step 1). Additive only: no existing screen reads these yet.
 * Daylight and Deep follow the same `dark` flag as AstraColors, so theme keys and labels are unchanged.
 */

@Immutable
data class OpticalColors(
    val dark: Boolean,
    // Canvas and surfaces
    val canvas: Color, val canvasRaised: Color, val canvasSunk: Color,
    val veil: Color, val veilStrong: Color, val hairline: Color, val divider: Color, val scrim: Color,
    // Text
    val ink: Color, val inkMuted: Color, val inkFaint: Color, val onAccent: Color,
    // Accent and optical
    val cobalt: Color, val cobaltFill: Color, val cobaltPressed: Color, val cobaltBright: Color,
    val indigoCore: Color, val indigoDeep: Color, val haze: Color, val lavender: Color, val bloom: Color,
    // Semantic
    val success: Color, val warning: Color, val error: Color,
    val disabledContent: Color, val disabledContainer: Color,
    /** Strength of the grain on optical forms (alpha of the noise tile). */
    val grain: Float,
) {
    fun soft(c: Color) = c.copy(alpha = if (dark) .14f else .10f)
}

val OpticalLight = OpticalColors(
    dark = false,
    canvas = Color(0xFFF6F7FB), canvasRaised = Color(0xFFFFFFFF), canvasSunk = Color(0xFFECEFF7),
    veil = Color(0xB8FFFFFF), veilStrong = Color(0xE6FFFFFF), hairline = Color(0x1F0B1433), divider = Color(0x140B1433), scrim = Color(0x660B1433),
    ink = Color(0xFF0B1433), inkMuted = Color(0xFF4A5374), inkFaint = Color(0xFF737B98), onAccent = Color.White,
    cobalt = Color(0xFF2541FF), cobaltFill = Color(0xFF2541FF), cobaltPressed = Color(0xFF1A2FD6), cobaltBright = Color(0xFF4F6BFF),
    indigoCore = Color(0xFF141A9E), indigoDeep = Color(0xFF0A0F5C), haze = Color(0xFFC9D3FF), lavender = Color(0xFFD9CCFF), bloom = Color.White,
    success = Color(0xFF08785A), warning = Color(0xFF985800), error = Color(0xFFC42B3B),
    // ink at 48% / 6%: disabled text stays legible (3.2:1 on canvas) although WCAG exempts it.
    disabledContent = Color(0x7A0B1433), disabledContainer = Color(0x0F0B1433),
    grain = .055f,
)

val OpticalDark = OpticalColors(
    dark = true,
    canvas = Color(0xFF05071A), canvasRaised = Color(0xFF0B1030), canvasSunk = Color(0xFF03040F),
    veil = Color(0xA310173D), veilStrong = Color(0xDB10173D), hairline = Color(0x24EEF1FF), divider = Color(0x17EEF1FF), scrim = Color(0x99000000),
    ink = Color(0xFFEEF1FF), inkMuted = Color(0xFFA9B2DA), inkFaint = Color(0xFF737CA6), onAccent = Color.White,
    cobalt = Color(0xFF6A82FF), cobaltFill = Color(0xFF3651FF), cobaltPressed = Color(0xFF2A41E6), cobaltBright = Color(0xFF9AACFF),
    indigoCore = Color(0xFF3A2BFF), indigoDeep = Color(0xFF120C6B), haze = Color(0xFF1B2A8F), lavender = Color(0xFF8E7BFF), bloom = Color(0x66DCE3FF),
    success = Color(0xFF3FD6A4), warning = Color(0xFFF4B860), error = Color(0xFFFF7B84),
    disabledContent = Color(0x61EEF1FF), disabledContainer = Color(0x14EEF1FF),
    grain = .07f,
)

fun opticalColors(dark: Boolean) = if (dark) OpticalDark else OpticalLight
val LocalOpticalColors = staticCompositionLocalOf { OpticalLight }

/** Shape cue that accompanies every status colour, so status never relies on colour alone. */
enum class StatusCue { Outline, Filled, Half, Paused, Marked }
@Immutable data class StatusStyle(val color: Color, val cue: StatusCue)

/** Visual mapping only; statuses, thresholds and transitions are unchanged. Completed = green, active = cobalt. */
fun OpticalColors.status(s: DayStatus): StatusStyle = when (s) {
    DayStatus.NOT_STARTED -> StatusStyle(inkMuted, StatusCue.Outline)
    DayStatus.IN_PROGRESS -> StatusStyle(cobalt, StatusCue.Filled)
    DayStatus.PARTIAL -> StatusStyle(warning, StatusCue.Half)
    DayStatus.DONE -> StatusStyle(success, StatusCue.Filled)
    DayStatus.COMPLETED_LATE -> StatusStyle(success, StatusCue.Outline)
    DayStatus.MISSED -> StatusStyle(error, StatusCue.Marked)
}
/** Timer paused ("On hold") uses the muted colour with a pause cue. */
fun OpticalColors.paused() = StatusStyle(inkMuted, StatusCue.Paused)

/** Permission states: always paired with an icon and text. */
enum class PermissionState { Granted, Required, Denied, Unavailable }
fun OpticalColors.permission(p: PermissionState): Color = when (p) {
    PermissionState.Granted -> success; PermissionState.Required -> warning
    PermissionState.Denied -> error; PermissionState.Unavailable -> inkMuted
}

// ---------------------------------------------------------------- typography

@OptIn(ExperimentalTextApi::class)
object OpticalFonts {
    private fun inter(w: Int) = Font(R.font.inter_variable, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    private fun mono(w: Int, width: Float) = Font(R.font.martian_mono_variable, FontWeight(w),
        variationSettings = FontVariation.Settings(FontVariation.weight(w), FontVariation.width(width)))
    val Inter = FontFamily(inter(300), inter(350), inter(400), inter(500), inter(600))
    /** Instrument Serif has a single 400 italic: never synthesise bold. */
    val Serif = FontFamily(Font(R.font.instrument_serif_italic, FontWeight.Normal, FontStyle.Italic))
    val Mono = FontFamily(mono(400, 100f), mono(500, 100f))
    val MonoWide = FontFamily(mono(500, 112.5f))
    val MonoCondensed = FontFamily(mono(300, 87.5f))
}

/** Type scale in sp (scales with Android font size). Mixed-case strings keep their case; only already-uppercase labels use monoLabel. */
object OpticalType {
    private fun s(f: FontFamily, size: Int, line: Int, w: Int, track: Double, c: Color, style: FontStyle = FontStyle.Normal, tnum: Boolean = false) =
        TextStyle(color = c, fontFamily = f, fontSize = size.sp, lineHeight = line.sp, fontWeight = FontWeight(w), fontStyle = style,
            letterSpacing = track.em, fontFeatureSettings = if (tnum) "tnum" else null)
    fun displayL(c: Color) = s(OpticalFonts.Inter, 40, 44, 300, -.030, c)
    fun displayM(c: Color) = s(OpticalFonts.Inter, 32, 36, 300, -.025, c)
    fun displayS(c: Color) = s(OpticalFonts.Inter, 24, 30, 350, -.015, c)
    /** One accent word beside a display line; 1.08× its size. */
    fun editorial(c: Color, besides: TextUnit = 32.sp) = TextStyle(color = c, fontFamily = OpticalFonts.Serif, fontStyle = FontStyle.Italic,
        fontWeight = FontWeight.Normal, fontSize = besides * 1.08f, letterSpacing = (-.010).em)
    fun title(c: Color) = s(OpticalFonts.Inter, 18, 24, 500, -.010, c)
    fun bodyL(c: Color) = s(OpticalFonts.Inter, 16, 24, 400, .0, c)
    fun body(c: Color) = s(OpticalFonts.Inter, 14, 21, 400, .005, c, tnum = true)
    fun bodyS(c: Color) = s(OpticalFonts.Inter, 13, 19, 400, .0, c, tnum = true)
    fun button(c: Color) = s(OpticalFonts.Inter, 14, 18, 600, .010, c)
    fun nav(c: Color) = s(OpticalFonts.Inter, 12, 14, 600, .010, c)
    /** Large progress percentages: Inter Light. */
    fun percent(c: Color, size: Int = 40) = s(OpticalFonts.Inter, size, (size * 1.05f).toInt(), 300, -.030, c, tnum = true)
    fun wordmark(c: Color) = s(OpticalFonts.MonoWide, 15, 18, 500, .42, c)
    fun monoLabel(c: Color) = s(OpticalFonts.Mono, 12, 16, 500, .080, c)
    fun monoData(c: Color, size: Int = 14) = s(OpticalFonts.Mono, size, (size * 1.3f).toInt(), 400, .020, c)
    /** Timer clock. */
    fun monoReadout(c: Color, size: Int = 44) = s(OpticalFonts.MonoCondensed, size, (size * 1.1f).toInt(), 300, -.020, c)
    /** Decorative annotations only (hidden from TalkBack). */
    fun annotation(c: Color) = s(OpticalFonts.Mono, 10, 13, 400, .060, c)
}

// ---------------------------------------------------------------- geometry and motion

object OpticalSpace { val xxs = 2.dp; val xs = 4.dp; val s = 8.dp; val m = 12.dp; val l = 16.dp; val xl = 20.dp; val xxl = 24.dp; val x3 = 32.dp; val x4 = 40.dp; val x5 = 56.dp }
object OpticalRadius { val none = 0.dp; val hairBox = 2.dp; val input = 8.dp; val panel = 16.dp; val sheet = 24.dp; val pill = 999.dp }
object OpticalStroke { val hairline = 1.dp; val focus = 2.dp; val ring = 2.dp; val track = 4.dp }
object OpticalTouch { val min = 48.dp; val switchTrackW = 52.dp; val switchTrackH = 32.dp; val switchThumb = 24.dp }
object OpticalMotion {
    val ease = CubicBezierEasing(.22f, .68f, .25f, 1f)
    /** Existing timings are kept; these are additions. */
    const val MARKER_MS = 600; const val FIELD_MS = 240
}
