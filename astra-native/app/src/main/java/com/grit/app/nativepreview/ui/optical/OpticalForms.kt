package com.grit.app.nativepreview.ui.optical

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/*
 * Signature optical forms. Technique: layered gradient brushes built once per size/theme in
 * drawWithCache; no runtime blur, no AGSL, no continuous animation. Works on API 26+ and in
 * Robolectric. Every form is decorative: semantics are cleared so TalkBack skips it.
 *
 * Composition rules taken from the reference: the darkest indigo core sits low and off-centre,
 * soft forms are cut by hard edges (crop, arch, column), and 1 dp lines sit next to diffusion.
 */

// ---------------------------------------------------------------- grain

/** 128 px noise tile, generated once (no asset). Light and dark speckles keep average luminance unchanged. */
private val grainBrush: ShaderBrush by lazy {
    val n = 128; val rng = Random(1729)
    val px = IntArray(n * n) {
        val a = rng.nextInt(0, 256)
        if (rng.nextBoolean()) (a shl 24) or 0xFFFFFF else (a shl 24)
    }
    ShaderBrush(ImageShader(Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888).asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
}

/** Grain inside a path (optical forms only). */
fun DrawScope.opticalGrain(path: Path, strength: Float) = clipPath(path) { drawRect(grainBrush, alpha = strength) }

// ---------------------------------------------------------------- sphere

/**
 * Volumetric cobalt sphere: indigo core displaced to [core] (fraction of the bounding box),
 * cobalt body, bright rim, haze limb, lavender light on the far side, and a soft halo of
 * [softness] × radius outside the silhouette. No specular gloss.
 */
fun DrawScope.opticalSphere(c: OpticalColors, center: Offset, radius: Float, core: Offset = Offset(.34f, .70f),
    softness: Float = .18f, grain: Boolean = true) {
    if (radius <= 0f) return
    // Halo: dissolves the silhouette into the canvas.
    if (softness > 0f) drawCircle(Brush.radialGradient(
        0f to c.haze.copy(alpha = .0f), (1f / (1f + softness)) * .92f to c.haze.copy(alpha = if (c.dark) .55f else .70f),
        1f to c.haze.copy(alpha = 0f), center = center, radius = radius * (1f + softness)), radius * (1f + softness), center)
    val coreAt = Offset(center.x - radius + 2 * radius * core.x, center.y - radius + 2 * radius * core.y)
    // Body: concentrated indigo core, cobalt mid, bright and hazy limb (the reference's lighter edge).
    drawCircle(Brush.radialGradient(
        0f to c.indigoDeep, .22f to c.indigoCore, .52f to c.cobaltFill, .78f to c.cobaltBright, 1f to c.haze,
        center = coreAt, radius = radius * 1.55f), radius, center)
    // Lavender light on the side opposite the core; brief transition, never an accent.
    val far = Offset(center.x + (center.x - coreAt.x) * .9f, center.y + (center.y - coreAt.y) * .9f)
    drawCircle(Brush.radialGradient(0f to c.lavender.copy(alpha = if (c.dark) .45f else .55f), 1f to c.lavender.copy(alpha = 0f),
        center = far, radius = radius * .85f), radius, center)
    // Bloom catching the lower limb, as light passing through.
    drawCircle(Brush.radialGradient(0f to c.bloom.copy(alpha = if (c.dark) .25f else .45f), 1f to Color.Transparent,
        center = Offset(center.x + radius * .15f, center.y + radius * .95f), radius = radius * .55f), radius, center)
    if (grain) opticalGrain(Path().apply { addOval(Rect(center, radius)) }, c.grain)
}

/** A whole sphere in its own box (orbs, variations). */
@Composable
fun OpticalSphere(modifier: Modifier, colors: OpticalColors, core: Offset = Offset(.34f, .70f), softness: Float = .18f) =
    Box(modifier.clearAndSetSemantics {}.drawWithCache {
        val r = min(size.width, size.height) / 2f / (1f + softness)
        onDrawBehind { opticalSphere(colors, center, r, core, softness) }
    })

/** Corner or edge from which a cropped lens enters its container. */
enum class LensEntry { BottomEnd, BottomStart, TopEnd, End, Bottom }

/**
 * Cropped optical lens: a sphere larger than its container, centred outside it, cut by the
 * container edge (reference screen 1). [scale] is the sphere diameter relative to the container's longer side.
 */
@Composable
fun CroppedLens(modifier: Modifier, colors: OpticalColors, entry: LensEntry = LensEntry.BottomEnd, scale: Float = 1.1f,
    softness: Float = .22f, content: @Composable () -> Unit = {}) =
    Box(modifier.clipToBounds().drawWithCache {
        val r = max(size.width, size.height) * scale / 2f
        val (cx, cy) = when (entry) {
            LensEntry.BottomEnd -> size.width - r * .62f to size.height - r * .02f
            LensEntry.BottomStart -> r * .62f to size.height - r * .02f
            LensEntry.TopEnd -> size.width + r * .18f to -r * .22f
            LensEntry.End -> size.width + r * .42f to size.height * .5f
            LensEntry.Bottom -> size.width * .5f to size.height + r * .52f
        }
        // Keep the indigo core inside the visible part of the cropped sphere, low and towards the open side.
        val core = when (entry) {
            LensEntry.BottomEnd -> Offset(.36f, .46f); LensEntry.BottomStart -> Offset(.64f, .46f)
            LensEntry.TopEnd -> Offset(.30f, .62f); LensEntry.End -> Offset(.22f, .58f); LensEntry.Bottom -> Offset(.42f, .30f)
        }
        onDrawBehind { opticalSphere(colors, Offset(cx, cy), r, core, softness) }
    }) { content() }

// ---------------------------------------------------------------- fields, ellipses, arches

/** Full-bleed diffused field (reference screen 2): cobalt sky, indigo concentration, lavender drift, white bloom below. */
fun DrawScope.diffusedField(c: OpticalColors, grain: Boolean = true) {
    val w = size.width; val h = size.height
    // Deep starts from navy-black indigo and lets cobalt concentrate mid-field; Daylight is a lit cobalt sky.
    drawRect(if (c.dark) Brush.verticalGradient(0f to c.indigoDeep, .40f to c.cobaltFill, .72f to c.haze, 1f to c.canvas)
        else Brush.verticalGradient(0f to c.cobaltFill, .45f to c.cobaltBright, .78f to c.haze, 1f to c.canvas))
    drawRect(Brush.radialGradient(0f to c.indigoCore.copy(alpha = .95f), .55f to c.indigoCore.copy(alpha = .35f), 1f to Color.Transparent,
        center = Offset(w * .18f, h * .30f), radius = max(w, h) * .55f))
    drawRect(Brush.radialGradient(0f to c.lavender.copy(alpha = .40f), 1f to Color.Transparent,
        center = Offset(w * .86f, h * .52f), radius = w * .55f))
    // Daylight: white bloom below. Deep: a low indigo-lavender glow instead (white haze on navy reads as grey).
    val glow = if (c.dark) c.lavender.copy(alpha = .30f) else c.bloom.copy(alpha = .95f)
    drawRect(Brush.radialGradient(0f to glow, .6f to glow.copy(alpha = glow.alpha * .28f), 1f to Color.Transparent,
        center = Offset(w * .5f, h * 1.02f), radius = w * .85f))
    if (grain) opticalGrain(Path().apply { addRect(Rect(Offset.Zero, size)) }, c.grain)
}

@Composable
fun DiffusedField(modifier: Modifier, colors: OpticalColors, content: @Composable () -> Unit = {}) =
    Box(modifier.drawBehind { diffusedField(colors) }) { content() }

/**
 * Refracted elliptical form: [layers] stretched soft bodies, each slightly offset and tinted,
 * suggesting light split by a lens without colour fringing.
 */
fun DrawScope.refractedEllipse(c: OpticalColors, stretch: Float = 1.9f, layers: Int = 3, grain: Boolean = true) {
    val r = min(size.width, size.height / stretch) / 2f
    val tints = listOf(c.indigoCore, c.cobaltFill, c.lavender)
    for (i in 0 until layers) {
        val dx = (i - (layers - 1) / 2f) * r * .16f
        val col = tints[i % tints.size]
        withTransform({ scale(1f, stretch, center) }) {
            drawCircle(Brush.radialGradient(0f to col.copy(alpha = if (i == 0) .95f else .55f), .62f to col.copy(alpha = .30f), 1f to Color.Transparent,
                center = Offset(center.x + dx, center.y + r * .18f), radius = r), r, Offset(center.x + dx, center.y))
        }
    }
    if (grain) opticalGrain(Path().apply { addOval(Rect(center.x - r * 1.2f, center.y - r * stretch, center.x + r * 1.2f, center.y + r * stretch)) }, c.grain)
}

@Composable
fun RefractedEllipse(modifier: Modifier, colors: OpticalColors, stretch: Float = 1.9f) =
    Box(modifier.clearAndSetSemantics {}.drawBehind { refractedEllipse(colors, stretch) })

/** Arch column (reference screen 3): a tall form with a round top, indigo core low in the column. */
fun DrawScope.opticalArch(c: OpticalColors, grain: Boolean = true) {
    val w = size.width; val h = size.height
    val path = Path().apply {
        moveTo(0f, h); lineTo(0f, w / 2f)
        arcTo(Rect(0f, 0f, w, w), 180f, 180f, false)
        lineTo(w, h); close()
    }
    clipPath(path) {
        drawRect(Brush.verticalGradient(0f to c.haze, .30f to c.cobaltBright, .62f to c.cobaltFill, 1f to c.indigoCore))
        drawRect(Brush.radialGradient(0f to c.indigoDeep, .5f to c.indigoCore.copy(alpha = .6f), 1f to Color.Transparent,
            center = Offset(w * .38f, h * .62f), radius = w * .9f))
        drawRect(Brush.radialGradient(0f to c.lavender.copy(alpha = .5f), 1f to Color.Transparent, center = Offset(w * .85f, w * .35f), radius = w * .6f))
        drawRect(Brush.horizontalGradient(0f to Color.Transparent, .82f to Color.Transparent, 1f to c.bloom.copy(alpha = .35f)))
        // The column dissolves into the canvas at its foot; only the arch top stays crisp.
        drawRect(Brush.verticalGradient(0f to Color.Transparent, .80f to Color.Transparent, 1f to c.canvas))
    }
    if (grain) opticalGrain(path, c.grain)
}

@Composable
fun OpticalArch(modifier: Modifier, colors: OpticalColors, content: @Composable () -> Unit = {}) =
    Box(modifier.drawBehind { opticalArch(colors) }) { content() }

// ---------------------------------------------------------------- orbit and marker

/**
 * Thin orbital trajectory: an elliptical arc from [startDeg] sweeping [sweepDeg], faded at both ends.
 * Returns nothing; use [orbitPoint] to place a marker on it.
 */
fun DrawScope.orbitTrajectory(color: Color, bounds: Rect, startDeg: Float, sweepDeg: Float, stroke: Dp = 1.dp,
    ticks: Int = 0, segments: Int = 72) {
    val sw = stroke.toPx()
    for (i in 0 until segments) {
        val t0 = i / segments.toFloat(); val t1 = (i + 1) / segments.toFloat()
        val fade = sin(((t0 + t1) / 2f) * PI).toFloat().coerceIn(0f, 1f)
        drawLine(color.copy(alpha = color.alpha * (.12f + .88f * fade)), orbitPoint(bounds, startDeg + sweepDeg * t0),
            orbitPoint(bounds, startDeg + sweepDeg * t1), sw, StrokeCap.Round)
    }
    if (ticks > 0) for (i in 0..ticks) {
        val a = startDeg + sweepDeg * i / ticks
        val p = orbitPoint(bounds, a); val q = orbitPoint(bounds.inflate(if (i % 5 == 0) 7.dp.toPx() else 4.dp.toPx()), a)
        drawLine(color.copy(alpha = color.alpha * .55f), p, q, sw)
    }
}

/** Point on the ellipse inscribed in [bounds] at [deg] (0° = 3 o'clock, clockwise). */
fun orbitPoint(bounds: Rect, deg: Float): Offset {
    val a = deg / 180f * PI.toFloat()
    return Offset(bounds.center.x + bounds.width / 2f * cos(a), bounds.center.y + bounds.height / 2f * sin(a))
}

/** Luminous orbital marker: localized glow, 1 dp ring, small luminous sphere with a pale core. */
fun DrawScope.orbitalMarker(c: OpticalColors, at: Offset, radius: Float) {
    localGlow(c.cobaltBright, at, radius * 3.2f, .32f)
    drawCircle(c.cobalt.copy(alpha = .55f), radius * 1.75f, at, style = Stroke(1.dp.toPx()))
    drawCircle(Brush.radialGradient(0f to Color.White, .35f to c.lavender, .78f to c.cobaltBright, 1f to c.cobaltFill,
        center = Offset(at.x - radius * .2f, at.y - radius * .25f), radius = radius * 1.1f), radius, at)
}

/** Localized optical glow; alpha capped to avoid bloom. */
fun DrawScope.localGlow(color: Color, at: Offset, radius: Float, alpha: Float = .3f) =
    drawCircle(Brush.radialGradient(0f to color.copy(alpha = alpha.coerceAtMost(.35f)), 1f to Color.Transparent, center = at, radius = radius), radius, at)

@Composable
fun OpticalMarker(modifier: Modifier, colors: OpticalColors) =
    Box(modifier.clearAndSetSemantics {}.drawBehind { orbitalMarker(colors, center, min(size.width, size.height) / 7f) })
