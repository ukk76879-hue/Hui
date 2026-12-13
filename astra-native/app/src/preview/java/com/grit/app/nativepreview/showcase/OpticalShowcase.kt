package com.grit.app.nativepreview.showcase

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toDrawable
import com.grit.app.nativepreview.data.DayStatus
import com.grit.app.nativepreview.data.LocalPrefs
import com.grit.app.nativepreview.ui.AstraIconView
import com.grit.app.nativepreview.ui.AstraIcons
import com.grit.app.nativepreview.ui.optical.*

/**
 * Ethereal Optical design-system showcase (preview flavor only). Not a production feature:
 * no launcher entry, no link from the app, never shipped in the production APK.
 */
class OpticalShowcaseActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dark = if (intent.hasExtra("dark")) intent.getBooleanExtra("dark", false) else LocalPrefs.get(this).themeCache == "dark"
        val c = opticalColors(dark)
        window.setBackgroundDrawable(c.canvas.toArgb().toDrawable())
        val t = android.graphics.Color.TRANSPARENT
        val bars = if (dark) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        setContent { CompositionLocalProvider(LocalOpticalColors provides c) { OpticalShowcase(c) } }
    }
}

/** Sections in display order; screenshot tests render each one on its own. */
val ShowcaseSections: List<Pair<String, @Composable (OpticalColors) -> Unit>> = listOf(
    "hero-editorial" to { c -> HeroEditorial(c) },
    "hero-immersive" to { c -> HeroImmersive(c) },
    "hero-column" to { c -> HeroColumn(c) },
    "palette" to { c -> PaletteSection(c) },
    "typography" to { c -> TypeSection(c) },
    "spheres" to { c -> SphereSection(c) },
    "lenses" to { c -> LensSection(c) },
    "controls" to { c -> ControlSection(c) },
    "surfaces" to { c -> SurfaceSection(c) },
    "progress" to { c -> ProgressSection(c) },
    "annotations" to { c -> AnnotationSection(c) },
)

@Composable
fun OpticalShowcase(c: OpticalColors) =
    Column(Modifier.fillMaxSize().background(c.canvas).verticalScroll(rememberScrollState()).windowInsetsPadding(WindowInsets.safeDrawing)) {
        ShowcaseSections.forEach { (_, section) -> section(c) }
    }

// ---------------------------------------------------------------- helpers

@Composable private fun T(text: String, style: TextStyle, modifier: Modifier = Modifier, align: TextAlign? = null) =
    BasicText(text, modifier, style = if (align != null) style.copy(textAlign = align) else style)

@Composable
private fun Wordmark(c: OpticalColors, tint: Color = c.ink) = Row(verticalAlignment = Alignment.CenterVertically) {
    AstraIconView(AstraIcons.Star, tint, 14.dp)
    Spacer(Modifier.width(8.dp))
    T("ASTRA", OpticalType.wordmark(tint))
}

@Composable
private fun RoundAction(c: OpticalColors, fill: Color = c.cobaltFill, glyph: Color = c.onAccent) =
    Box(Modifier.size(32.dp).clip(CircleShape).background(fill).drawBehind {
        val w = 10.dp.toPx(); val y = center.y; val g = 3.dp.toPx(); val sw = 1.5.dp.toPx()
        drawLine(glyph, Offset(center.x - w / 2, y - g), Offset(center.x + w / 2, y - g), sw)
        drawLine(glyph, Offset(center.x - w / 2, y + g), Offset(center.x + w / 2, y + g), sw)
    })

@Composable
private fun SectionHead(index: Int, title: String, c: OpticalColors) = Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 40.dp, bottom = 16.dp),
    verticalAlignment = Alignment.Bottom) {
    T(title, OpticalType.displayS(c.ink), Modifier.weight(1f))
    IndexMark(index, 8, c)
}

@Composable private fun Caption(text: String, c: OpticalColors, modifier: Modifier = Modifier) = T(text, OpticalType.annotation(c.inkMuted), modifier)

private fun hex(color: Color) = "#%06X".format(color.toArgb() and 0xFFFFFF) + if (color.alpha < 1f) " · ${(color.alpha * 100).toInt()}%" else ""

// ---------------------------------------------------------------- reference compositions

/** Reference screen 1: near-white canvas, boxed title, technical notes, a lens rising from the lower right. */
@Composable
private fun HeroEditorial(c: OpticalColors) = Box(Modifier.fillMaxWidth().height(720.dp).background(c.canvas)) {
    CroppedLens(Modifier.align(Alignment.BottomEnd).fillMaxWidth().height(360.dp), c, LensEntry.BottomEnd, scale = .95f)
    EdgeCaption("ASTRA — OPTICAL SYSTEM — BUILD THROUGH ACTION", c, Modifier.align(Alignment.CenterStart).padding(start = 8.dp))
    Column(Modifier.fillMaxWidth().padding(start = 32.dp, end = 20.dp, top = 22.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Wordmark(c); Spacer(Modifier.weight(1f)); RoundAction(c) }
        AnnotationPill("1 / 001", c, Modifier.padding(top = 14.dp))
        Row(Modifier.padding(top = 30.dp)) {
            Spacer(Modifier.fillMaxWidth(.30f))
            Column {
                Box(Modifier.boundingBox(c)) {
                    Column {
                        T("Every", OpticalType.displayM(c.ink))
                        Row(verticalAlignment = Alignment.Bottom) {
                            T("promise ", OpticalType.displayM(c.ink)); T("kept.", OpticalType.editorial(c.cobalt))
                        }
                    }
                }
                AnnotationPill("BEGIN", c, Modifier.padding(top = 14.dp), filled = true)
                Canvas(Modifier.padding(top = 10.dp).size(58.dp, 26.dp)) {
                    val r = size.height / 2 - 1; val sw = 1.dp.toPx()
                    drawCircle(c.cobalt.copy(alpha = .7f), r, Offset(r + 1, center.y), style = Stroke(sw))
                    drawCircle(c.lavender, r, Offset(r * 2.2f, center.y), style = Stroke(sw))
                }
            }
        }
        Column(Modifier.padding(top = 46.dp)) {
            T("DAILY TARGET", OpticalType.monoData(c.ink, 15))
            T("01 — 30 min of deep reading\n       duration, every day", OpticalType.annotation(c.inkMuted), Modifier.padding(top = 10.dp))
            T("02 — 10 check-ins\n       completion, resets 00:00", OpticalType.annotation(c.inkMuted), Modifier.padding(top = 8.dp))
            T("CONSISTENCY INDEX", OpticalType.monoData(c.cobalt, 15), Modifier.padding(top = 36.dp))
            T("0.71 — kept\n       across 21 days", OpticalType.annotation(c.inkMuted), Modifier.padding(top = 6.dp))
        }
    }
}

/** Reference screen 2: immersive cobalt field, boxed title, a horizon orbit with a luminous marker. */
@Composable
private fun HeroImmersive(c: OpticalColors) = DiffusedField(Modifier.fillMaxWidth().height(720.dp), c) {
    val onField = c.copy(cobalt = Color.White.copy(alpha = .85f), canvasRaised = c.cobaltFill, inkMuted = Color.White.copy(alpha = .8f))
    Column(Modifier.fillMaxSize().padding(top = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Wordmark(c, Color.White); Spacer(Modifier.weight(1f)); RoundAction(c, Color.White, c.cobaltFill)
        }
        Row(Modifier.padding(top = 26.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("DURATION", "CURRENT", "RECORD").forEachIndexed { i, s ->
                T(s, OpticalType.annotation(if (i == 1) c.cobaltFill else Color.White), Modifier
                    .then(if (i == 1) Modifier.background(Color.White, RoundedCornerShape(50)) else Modifier.border(1.dp, Color.White.copy(alpha = .5f), RoundedCornerShape(50)))
                    .padding(horizontal = 12.dp, vertical = 5.dp))
            }
        }
        Box(Modifier.padding(top = 40.dp).boundingBox(onField)) { T("Read", OpticalType.displayL(Color.White)) }
        T("Thirty minutes of deliberate reading. The orbit fills as the current flows.", OpticalType.body(Color.White.copy(alpha = .9f)),
            Modifier.padding(top = 18.dp).widthIn(max = 280.dp), TextAlign.Center)
        T("29:59", OpticalType.monoReadout(Color.White, 56), Modifier.padding(top = 26.dp))
        T("REMAINING", OpticalType.annotation(Color.White.copy(alpha = .8f)))
        Spacer(Modifier.weight(1f))
        T("Hold to pause…", OpticalType.annotation(c.inkMuted), Modifier.padding(bottom = 6.dp))
        Box(Modifier.fillMaxWidth().height(150.dp).drawBehind {
            val w = size.width
            val b = Rect(-w * .25f, 34.dp.toPx(), w * 1.25f, 34.dp.toPx() + w * 1.1f)
            orbitTrajectory(c.ink.copy(alpha = if (c.dark) .75f else .55f), b, 196f, 148f)
            orbitalMarker(c, orbitPoint(b, 270f), 9.dp.toPx())
        })
        T("CURRENT", OpticalType.annotation(c.inkMuted))
        T("READ · 30 MIN", OpticalType.monoData(c.ink, 15), Modifier.padding(top = 4.dp, bottom = 30.dp))
    }
}

/** Reference screen 3: an arch column cut by the screen edge, a measurement rail and a boxed readout. */
@Composable
private fun HeroColumn(c: OpticalColors) = Box(Modifier.fillMaxWidth().height(720.dp).background(c.canvas)) {
    OpticalArch(Modifier.padding(top = 92.dp).offset(x = (-44).dp).width(290.dp).height(470.dp), c)
    Column(Modifier.padding(start = 24.dp, top = 22.dp, end = 20.dp).fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) { Wordmark(c); Spacer(Modifier.weight(1f)); RoundAction(c) }
    }
    Column(Modifier.padding(start = 24.dp, top = 168.dp).width(196.dp)) {
        T("Consistency", OpticalType.displayM(Color.White))
        T("Kept days across every commitment, measured against the plan you set.", OpticalType.bodyS(Color.White.copy(alpha = .88f)), Modifier.padding(top = 12.dp))
    }
    Column(Modifier.padding(start = 24.dp, top = 440.dp)) {
        T("OBSERVATION LOG", OpticalType.monoData(Color.White, 15))
        T("07 — entries\n       this week", OpticalType.annotation(Color.White.copy(alpha = .85f)), Modifier.padding(top = 6.dp))
    }
    // Measurement rail
    Column(Modifier.align(Alignment.TopEnd).padding(top = 150.dp, end = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Caption("PLAN", c)
        Box(Modifier.padding(top = 8.dp).width(40.dp).height(400.dp)) {
            TickRuler(c, Modifier.fillMaxSize(), ticks = 40, vertical = true)
            OpticalMarker(Modifier.align(Alignment.TopCenter).offset(y = 76.dp).size(68.dp), c)
        }
        Caption("KEPT", c, Modifier.padding(top = 8.dp))
    }
    Row(Modifier.align(Alignment.BottomStart).padding(start = 24.dp, bottom = 40.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Readout("CURRENT STREAK", "05 · 07 · 21", c)
        Readout("KEPT", "71%", c)
    }
}

// ---------------------------------------------------------------- specimens

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PaletteSection(c: OpticalColors) = Column(Modifier.fillMaxWidth().background(c.canvas)) {
    SectionHead(1, if (c.dark) "Palette — Deep" else "Palette — Daylight", c)
    val groups = listOf(
        "CANVAS AND SURFACES" to listOf("canvas" to c.canvas, "raised" to c.canvasRaised, "sunk" to c.canvasSunk, "veil" to c.veil, "veilStrong" to c.veilStrong, "hairline" to c.hairline),
        "TEXT" to listOf("ink" to c.ink, "inkMuted" to c.inkMuted, "inkFaint" to c.inkFaint),
        "ACCENT AND OPTICAL" to listOf("cobalt" to c.cobalt, "cobaltFill" to c.cobaltFill, "pressed" to c.cobaltPressed, "bright" to c.cobaltBright,
            "indigoCore" to c.indigoCore, "indigoDeep" to c.indigoDeep, "haze" to c.haze, "lavender" to c.lavender),
        "SEMANTIC" to listOf("success" to c.success, "warning" to c.warning, "error" to c.error, "disabled" to c.disabledContent),
    )
    groups.forEach { (g, list) ->
        T(g, OpticalType.monoLabel(c.inkMuted), Modifier.padding(start = 24.dp, top = 12.dp, bottom = 8.dp))
        FlowRow(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            list.forEach { (n, col) ->
                Column(Modifier.width(96.dp)) {
                    Box(Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(OpticalRadius.input)).background(c.canvasRaised).background(col)
                        .border(1.dp, c.hairline, RoundedCornerShape(OpticalRadius.input)))
                    T(n, OpticalType.bodyS(c.ink), Modifier.padding(top = 4.dp))
                    Caption(hex(col), c)
                }
            }
        }
    }
    T("STATUS — COLOUR PLUS SHAPE", OpticalType.monoLabel(c.inkMuted), Modifier.padding(start = 24.dp, top = 20.dp, bottom = 8.dp))
    FlowRow(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DayStatus.entries.forEach { s -> StatusChip(s.label, c.status(s), c) }
        StatusChip("ON HOLD", c.paused(), c)
    }
    T("PERMISSIONS", OpticalType.monoLabel(c.inkMuted), Modifier.padding(start = 24.dp, top = 20.dp, bottom = 8.dp))
    FlowRow(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(PermissionState.Granted to "Usage access granted", PermissionState.Required to "Accessibility required",
            PermissionState.Denied to "Notifications denied", PermissionState.Unavailable to "Unavailable on this device").forEach { (p, label) ->
            val cue = when (p) { PermissionState.Granted -> StatusCue.Filled; PermissionState.Required -> StatusCue.Half; PermissionState.Denied -> StatusCue.Marked; else -> StatusCue.Outline }
            StatusChip(label, StatusStyle(c.permission(p), cue), c, upper = false)
        }
    }
    Spacer(Modifier.height(24.dp))
}

@Composable
private fun StatusChip(label: String, s: StatusStyle, c: OpticalColors, upper: Boolean = true) =
    Row(Modifier.heightIn(min = 32.dp).background(c.soft(s.color), RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        CueGlyph(s, Modifier.size(12.dp))
        Spacer(Modifier.width(8.dp))
        T(label, if (upper) OpticalType.monoLabel(s.color) else OpticalType.bodyS(s.color))
    }

@Composable
fun CueGlyph(s: StatusStyle, modifier: Modifier) = Canvas(modifier) {
    val r = size.minDimension / 2 - 1.dp.toPx(); val sw = 1.5.dp.toPx()
    when (s.cue) {
        StatusCue.Outline -> drawCircle(s.color, r, style = Stroke(sw))
        StatusCue.Filled -> drawCircle(s.color, r)
        StatusCue.Half -> { drawCircle(s.color, r, style = Stroke(sw)); drawArc(s.color, 90f, 180f, true, Offset(center.x - r, center.y - r), Size(r * 2, r * 2)) }
        StatusCue.Paused -> { val w = r * .5f; drawRect(s.color, Offset(center.x - r * .8f, center.y - r), Size(w, r * 2)); drawRect(s.color, Offset(center.x + r * .3f, center.y - r), Size(w, r * 2)) }
        StatusCue.Marked -> { drawCircle(s.color, r, style = Stroke(sw)); drawLine(s.color, Offset(center.x - r * .7f, center.y + r * .7f), Offset(center.x + r * .7f, center.y - r * .7f), sw) }
    }
}

@Composable
private fun TypeSection(c: OpticalColors) = Column(Modifier.fillMaxWidth().background(c.canvas).padding(bottom = 24.dp)) {
    SectionHead(2, "Typography", c)
    @Composable fun Spec(role: String, meta: String, content: @Composable () -> Unit) = Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp)) {
        Caption(role.uppercase(), c); Caption(meta, c)
        Box(Modifier.padding(top = 6.dp)) { content() }
    }
    Spec("displayL", "Inter 300 · 40/44") { T("Your progress", OpticalType.displayL(c.ink)) }
    Spec("displayM + editorial", "Inter 300 · Instrument Serif") {
        Row(verticalAlignment = Alignment.Bottom) { T("Protect your ", OpticalType.displayM(c.ink)); T("attention.", OpticalType.editorial(c.cobalt)) }
    }
    Spec("displayS", "Inter 350 · 24/30") { T("Daily app limits", OpticalType.displayS(c.ink)) }
    Spec("title", "Inter 500 · 18/24") { T("Study Electronics", OpticalType.title(c.ink)) }
    Spec("bodyL / body / bodyS", "Inter 400 · 16 · 14 · 13") {
        Column {
            T("Define a commitment and a daily target.", OpticalType.bodyL(c.ink))
            T("Time is logged automatically, every day.", OpticalType.body(c.inkMuted))
            T("Resets daily at 00:00 · Usage stays on your device.", OpticalType.bodyS(c.inkMuted))
        }
    }
    Spec("button / nav", "Inter 600 · 14 · 12") { Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) { T("Start Commitment", OpticalType.button(c.cobalt)); T("Commitments", OpticalType.nav(c.inkMuted)) } }
    Spec("percent", "Inter 300 · tabular") { Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) { T("71%", OpticalType.percent(c.ink)); T("100%", OpticalType.percent(c.success)) } }
    Spec("monoReadout", "Martian Mono 300 · width 87.5") { T("29:59", OpticalType.monoReadout(c.ink)) }
    Spec("wordmark", "Martian Mono 500 · width 112.5 · +0.42em") { Wordmark(c) }
    Spec("monoLabel / monoData", "Martian Mono 500 · 400") {
        Column { T("DISTRACTION BLOCKERS", OpticalType.monoLabel(c.inkMuted)); T("ELAPSED 0:12:40 · TARGET 1:00:00", OpticalType.monoData(c.ink, 13)) }
    }
    Spec("annotation (decorative)", "Martian Mono 400 · 10/13") { T("01 — define a commitment\n       and a daily target", OpticalType.annotation(c.inkMuted)) }
}

@Composable
private fun SphereSection(c: OpticalColors) = Column(Modifier.fillMaxWidth().background(c.canvas).padding(bottom = 24.dp)) {
    SectionHead(3, "Optical forms", c)
    @Composable fun Cell(label: String, content: @Composable BoxScope.() -> Unit) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(104.dp), contentAlignment = Alignment.Center, content = content)
        T(label, OpticalType.annotation(c.inkMuted), Modifier.padding(top = 6.dp).width(104.dp), TextAlign.Center)
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        Cell("CORE LOW-LEFT") { OpticalSphere(Modifier.size(100.dp), c) }
        Cell("CORE LOW-RIGHT") { OpticalSphere(Modifier.size(100.dp), c, core = Offset(.70f, .72f)) }
        Cell("CORE HIGH") { OpticalSphere(Modifier.size(100.dp), c, core = Offset(.45f, .25f)) }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        Cell("HARD EDGE") { OpticalSphere(Modifier.size(100.dp), c, softness = 0f) }
        Cell("DIFFUSED") { OpticalSphere(Modifier.size(100.dp), c, softness = .4f) }
        Cell("MARKER") { OpticalMarker(Modifier.size(100.dp), c) }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        Cell("REFRACTED") { RefractedEllipse(Modifier.size(80.dp, 104.dp), c) }
        Cell("LOCAL GLOW") { Box(Modifier.size(100.dp).drawBehind { localGlow(c.cobaltBright, center, size.minDimension / 2, .35f); drawCircle(c.cobaltFill, 4.dp.toPx(), center) }) }
        Cell("ORBIT") { Box(Modifier.size(100.dp).drawBehind {
            val b = Rect(6.dp.toPx(), 22.dp.toPx(), size.width - 6.dp.toPx(), size.height - 22.dp.toPx())
            orbitTrajectory(c.ink.copy(alpha = .6f), b, 150f, 300f, ticks = 20); orbitalMarker(c, orbitPoint(b, 330f), 5.dp.toPx())
        }) }
    }
    Caption("GRAIN APPLIES INSIDE OPTICAL FORMS ONLY · NO BLUR · NO SHADER · STATIC UNLESS DATA CHANGES", c, Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp))
}

@Composable
private fun LensSection(c: OpticalColors) = Column(Modifier.fillMaxWidth().background(c.canvas).padding(bottom = 24.dp)) {
    SectionHead(4, "Cropped lenses", c)
    @Composable fun Panel(label: String, modifier: Modifier, content: @Composable () -> Unit) = Box(modifier.clip(RoundedCornerShape(OpticalRadius.panel))
        .background(c.canvasRaised).border(1.dp, c.hairline, RoundedCornerShape(OpticalRadius.panel))) {
        content(); Caption(label, c, Modifier.padding(12.dp))
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Panel("BOTTOM END", Modifier.weight(1f).height(200.dp)) { CroppedLens(Modifier.fillMaxSize(), c, LensEntry.BottomEnd) }
        Panel("TOP END", Modifier.weight(1f).height(200.dp)) { CroppedLens(Modifier.fillMaxSize(), c, LensEntry.TopEnd, scale = 1.0f) }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Panel("EDGE", Modifier.weight(1f).height(200.dp)) { CroppedLens(Modifier.fillMaxSize(), c, LensEntry.End, scale = 1.2f) }
        Panel("HORIZON", Modifier.weight(1f).height(200.dp)) { CroppedLens(Modifier.fillMaxSize(), c, LensEntry.Bottom, scale = 1.25f) }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Panel("ARCH", Modifier.weight(1f).height(220.dp)) { OpticalArch(Modifier.padding(top = 36.dp, start = 24.dp).width(110.dp).fillMaxSize(), c) }
        Panel("FIELD", Modifier.weight(1f).height(220.dp)) { DiffusedField(Modifier.fillMaxSize(), c) }
    }
}

@Composable
private fun SpecimenButton(label: String, kind: Int, c: OpticalColors, enabled: Boolean = true) {
    val shape = RoundedCornerShape(50)
    val (bg, fg, edge) = when {
        !enabled -> Triple(c.disabledContainer, c.disabledContent, Color.Transparent)
        kind == 0 -> Triple(c.cobaltFill, c.onAccent, Color.Transparent)
        kind == 1 -> Triple(c.veil, c.cobalt, c.cobalt.copy(alpha = .4f))
        kind == 2 -> Triple(Color.Transparent, c.cobalt, Color.Transparent)
        else -> Triple(Color.Transparent, c.error, c.error.copy(alpha = .5f))
    }
    Box(Modifier.heightIn(min = OpticalTouch.min).clip(shape).background(bg).border(1.dp, edge, shape).padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
        T(label, OpticalType.button(fg))
    }
}

@Composable
private fun SpecimenSwitch(label: String, on: Boolean, c: OpticalColors, enabled: Boolean = true) =
    Row(Modifier.fillMaxWidth().heightIn(min = OpticalTouch.min).padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
        T(label, OpticalType.body(if (enabled) c.ink else c.disabledContent), Modifier.weight(1f))
        val track = when { !enabled -> c.disabledContainer; on -> c.cobaltFill; else -> c.ink.copy(alpha = if (c.dark) .20f else .12f) }
        Box(Modifier.size(OpticalTouch.switchTrackW, OpticalTouch.switchTrackH).background(track, RoundedCornerShape(50)), contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart) {
            Box(Modifier.padding(4.dp).size(OpticalTouch.switchThumb).background(if (enabled) Color.White else c.canvasRaised, CircleShape)
                .border(1.dp, if (on) Color.Transparent else c.hairline, CircleShape))
        }
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ControlSection(c: OpticalColors) = Column(Modifier.fillMaxWidth().background(c.canvas).padding(bottom = 24.dp)) {
    SectionHead(5, "Controls", c)
    FlowRow(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SpecimenButton("Start Commitment", 0, c); SpecimenButton("Lens", 1, c); SpecimenButton("Progress", 2, c)
        SpecimenButton("Delete permanently", 3, c); SpecimenButton("Creating…", 0, c, enabled = false)
    }
    Caption("MIN HEIGHT 48 DP · PRESS SCALE 0.975 KEPT · DISABLED USES TOKENS, NOT OPACITY", c, Modifier.padding(start = 24.dp, top = 10.dp, bottom = 12.dp))
    SpecimenSwitch("Haptic feedback", true, c)
    Box(Modifier.padding(horizontal = 24.dp).fillMaxWidth().height(1.dp).background(c.divider))
    SpecimenSwitch("Glass Effect", false, c)
    Box(Modifier.padding(horizontal = 24.dp).fillMaxWidth().height(1.dp).background(c.divider))
    SpecimenSwitch("Show focus pill", false, c, enabled = false)
    Caption("WHOLE 48 DP ROW IS THE TARGET (STEP 2) · ONE EVENT PER TAP", c, Modifier.padding(start = 24.dp, top = 8.dp))
}

@Composable
private fun SurfaceSection(c: OpticalColors) = Column(Modifier.fillMaxWidth().background(c.canvas).padding(bottom = 24.dp)) {
    SectionHead(6, "Translucent surfaces", c)
    Box(Modifier.padding(horizontal = 24.dp).fillMaxWidth().heightIn(min = 380.dp).clip(RoundedCornerShape(OpticalRadius.panel))) {
        CroppedLens(Modifier.matchParentSize(), c, LensEntry.BottomEnd, scale = 1.05f)
        Column(Modifier.padding(16.dp).padding(bottom = 70.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.fillMaxWidth(.78f).background(c.veil, RoundedCornerShape(OpticalRadius.panel))
            .border(1.dp, c.hairline, RoundedCornerShape(OpticalRadius.panel)).padding(16.dp)) {
            T("VEIL · 72%", OpticalType.monoLabel(c.cobalt)); T("Panels read as paper laid over light: hairline edge, no gloss, no shadow.", OpticalType.bodyS(c.ink), Modifier.padding(top = 6.dp))
        }
        Column(Modifier.align(Alignment.End).fillMaxWidth(.66f).background(c.veilStrong, RoundedCornerShape(OpticalRadius.sheet))
            .border(1.dp, c.hairline, RoundedCornerShape(OpticalRadius.sheet)).padding(16.dp)) {
            T("VEIL STRONG · SHEETS", OpticalType.monoLabel(c.cobalt)); T("Also the header and nav when Glass Effect is off.", OpticalType.bodyS(c.ink), Modifier.padding(top = 6.dp))
        }
        }
        // Nav specimen: mixed-case labels kept (tested), active = cobalt + dot.
        Row(Modifier.align(Alignment.BottomCenter).padding(12.dp).fillMaxWidth().height(58.dp).background(c.veilStrong, RoundedCornerShape(50))
            .border(1.dp, c.hairline, RoundedCornerShape(50)), verticalAlignment = Alignment.CenterVertically) {
            listOf("Today", "Commitments", "Progress", "Shield").forEachIndexed { i, s ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(5.dp).background(if (i == 0) c.cobalt else Color.Transparent, CircleShape))
                    T(s, OpticalType.nav(if (i == 0) c.cobalt else c.inkMuted), Modifier.padding(top = 4.dp))
                }
            }
        }
    }
}

@Composable
private fun ProgressSection(c: OpticalColors) = Column(Modifier.fillMaxWidth().background(c.canvas).padding(bottom = 24.dp)) {
    SectionHead(7, "Progress", c)
    listOf(0f to "NOT STARTED · 0%", .42f to "IN PROGRESS · 42%", 1f to "DONE · 100%").forEach { (p, label) ->
        Column(Modifier.padding(horizontal = 24.dp, vertical = 6.dp)) {
            Caption(label, c); OpticalLinearProgress(p, c, Modifier.padding(top = 4.dp), reduced = true, done = p >= 1f)
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        OpticalRingProgress(.71f, c, Modifier.size(140.dp), "Consistency 71 percent", reduced = true) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) { T("71%", OpticalType.percent(c.ink, 34)); Caption("KEPT", c) }
        }
        OpticalRingProgress(1f, c, Modifier.size(140.dp), "Completion 100 percent", reduced = true, done = true) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) { T("100%", OpticalType.percent(c.success, 34)); Caption("DONE", c) }
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.Center) {
        OpticalRingProgress(.18f, c, Modifier.size(220.dp), "Timer 29 minutes 59 seconds remaining", reduced = true) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) { T("29:59", OpticalType.monoReadout(c.ink, 40)); Caption("REMAINING", c) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AnnotationSection(c: OpticalColors) = Box(Modifier.fillMaxWidth().background(c.canvas).padding(bottom = 32.dp)) {
    EdgeCaption("ANNOTATION KIT — DECORATIVE PARTS ARE HIDDEN FROM TALKBACK", c, Modifier.align(Alignment.CenterEnd).padding(end = 6.dp))
    Column(Modifier.fillMaxWidth()) {
        SectionHead(8, "Annotations", c)
        Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            FlowRow(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Box(Modifier.boundingBox(c)) { T("Selection", OpticalType.displayS(c.ink)) }
                AnnotationPill("EXPLORE", c, filled = true); AnnotationPill("1 / 001", c)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) { IndexMark(1, 4, c); IndexMark(2, 4, c); IndexMark(3, 4, c); IndexMark(4, 4, c) }
            TickRuler(c, Modifier.fillMaxWidth(.86f).height(12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Readout("ELAPSED", "0:12:40", c); Readout("TARGET", "1:00:00", c); Readout("LEFT", "0:47:20", c)
            }
            T("REFRACTION INDEX", OpticalType.monoData(c.cobalt, 15))
            Caption("01 — mono annotations sit next to diffusion,\n       never on top of busy gradients", c)
        }
    }
}
