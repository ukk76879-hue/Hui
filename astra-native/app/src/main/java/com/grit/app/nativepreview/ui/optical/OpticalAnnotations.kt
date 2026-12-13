package com.grit.app.nativepreview.ui.optical

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.min

/*
 * Technical annotation kit: 1 dp cobalt lines and mono type laid next to optical diffusion.
 * Decorative pieces clear their semantics; readouts and progress keep theirs.
 */

/** Bounding box with corner handles around [content] (selection / focus emphasis). Content semantics are untouched. */
fun Modifier.boundingBox(c: OpticalColors, handle: androidx.compose.ui.unit.Dp = 5.dp, inset: androidx.compose.ui.unit.Dp = 6.dp) =
    this.padding(inset).drawWithContent {
        drawContent()
        val i = inset.toPx(); val h = handle.toPx(); val sw = 1.dp.toPx()
        val r = Rect(-i + h / 2, -i + h / 2, size.width + i - h / 2, size.height + i - h / 2)
        drawRect(c.cobalt, r.topLeft, r.size, style = Stroke(sw))
        for (p in listOf(r.topLeft, r.topRight, r.bottomLeft, r.bottomRight)) {
            drawRect(c.canvasRaised, Offset(p.x - h / 2, p.y - h / 2), Size(h, h))
            drawRect(c.cobalt, Offset(p.x - h / 2, p.y - h / 2), Size(h, h), style = Stroke(sw))
        }
    }

/** "01 / 04" index mark. Decorative. */
@Composable
fun IndexMark(index: Int, total: Int, c: OpticalColors, modifier: Modifier = Modifier) =
    BasicText("%02d / %02d".format(index, total), modifier.clearAndSetSemantics {}, style = OpticalType.annotation(c.inkMuted))

/** Small pill annotation (e.g. "1 / 001", "EXPLORE"). Decorative unless used as a control by the caller. */
@Composable
fun AnnotationPill(text: String, c: OpticalColors, modifier: Modifier = Modifier, filled: Boolean = false) =
    BasicText(text, modifier.clearAndSetSemantics {}
        .then(if (filled) Modifier.drawBehind { drawRoundRect(c.cobaltFill, cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2)) }
        else Modifier.border(1.dp, c.cobalt.copy(alpha = .6f), RoundedCornerShape(50)))
        .padding(horizontal = 10.dp, vertical = 4.dp),
        style = OpticalType.annotation(if (filled) c.onAccent else c.cobalt))

/** Tick ruler: [ticks] divisions, every [majorEvery]th longer. Horizontal or vertical. Decorative. */
@Composable
fun TickRuler(c: OpticalColors, modifier: Modifier, ticks: Int = 40, majorEvery: Int = 5, vertical: Boolean = false) =
    Box(modifier.clearAndSetSemantics {}.drawBehind {
        val sw = 1.dp.toPx(); val minor = 4.dp.toPx(); val major = 9.dp.toPx()
        for (i in 0..ticks) {
            val len = if (i % majorEvery == 0) major else minor
            val col = c.ink.copy(alpha = if (i % majorEvery == 0) .45f else .22f)
            if (vertical) { val y = size.height * i / ticks; drawLine(col, Offset(size.width / 2 - len / 2, y), Offset(size.width / 2 + len / 2, y), sw) }
            else { val x = size.width * i / ticks; drawLine(col, Offset(x, size.height), Offset(x, size.height - len), sw) }
        }
    })

/** Boxed data readout (reference screen 3). Functional: label and value are read together. */
@Composable
fun Readout(label: String, value: String, c: OpticalColors, modifier: Modifier = Modifier) =
    Column(modifier.semantics(mergeDescendants = true) {}.border(1.dp, c.cobalt.copy(alpha = .7f), RoundedCornerShape(OpticalRadius.hairBox))
        .padding(horizontal = 10.dp, vertical = 8.dp)) {
        BasicText(label, style = OpticalType.monoLabel(c.cobalt))
        BasicText(value, Modifier.padding(top = 2.dp), style = OpticalType.monoData(c.ink))
    }

/** Caption rotated 90° along a screen edge (reference screen 1). Decorative; layout swaps width and height. */
@Composable
fun EdgeCaption(text: String, c: OpticalColors, modifier: Modifier = Modifier) =
    BasicText(text, modifier.clearAndSetSemantics {}
        .layout { m, k ->
            val p = m.measure(Constraints(maxWidth = if (k.hasBoundedHeight) k.maxHeight else Constraints.Infinity))
            layout(p.height, p.width) { p.placeWithLayer(-(p.width - p.height) / 2, (p.width - p.height) / 2) { rotationZ = -90f } }
        }, style = OpticalType.annotation(c.inkFaint), maxLines = 1)

// ---------------------------------------------------------------- progress

/**
 * Linear progress: 4 dp sunk track with 10 % ticks, cobalt → bright fill, luminous marker at the head.
 * [progress] in 0..1. Exposes progress semantics; [reduced] snaps instead of animating.
 */
@Composable
fun OpticalLinearProgress(progress: Float, c: OpticalColors, modifier: Modifier = Modifier, reduced: Boolean = false, done: Boolean = false) {
    val p by animateFloatAsState(progress.coerceIn(0f, 1f), if (reduced) snap() else tween(OpticalMotion.MARKER_MS, easing = OpticalMotion.ease), label = "progress")
    Box(modifier.fillMaxWidth().height(20.dp).semantics { progressBarRangeInfo = ProgressBarRangeInfo(progress.coerceIn(0f, 1f), 0f..1f) }.drawBehind {
        val y = size.height / 2; val t = OpticalStroke.track.toPx(); val head = 4.dp.toPx()
        val x0 = head; val x1 = size.width - head; val x = x0 + (x1 - x0) * p
        drawLine(c.ink.copy(alpha = if (c.dark) .14f else .08f), Offset(x0, y), Offset(x1, y), t, StrokeCap.Round)
        for (i in 1..9) { val tx = x0 + (x1 - x0) * i / 10f; drawLine(c.ink.copy(alpha = .18f), Offset(tx, y + t), Offset(tx, y + t + 3.dp.toPx()), 1.dp.toPx()) }
        if (p > 0f) {
            val fill = if (done) Brush.horizontalGradient(listOf(c.success, c.success), x0, x) else Brush.horizontalGradient(listOf(c.cobaltFill, c.cobaltBright), x0, x)
            drawLine(fill, Offset(x0, y), Offset(x, y), t, StrokeCap.Round)
            if (done) drawCircle(c.success, head, Offset(x, y)) else orbitalMarker(c, Offset(x, y), head)
        }
    })
}

/** Ring progress on a thin orbit with a luminous marker. [content] sits in the centre. */
@Composable
fun OpticalRingProgress(progress: Float, c: OpticalColors, modifier: Modifier, label: String, reduced: Boolean = false, done: Boolean = false,
    content: @Composable () -> Unit = {}) {
    val p by animateFloatAsState(progress.coerceIn(0f, 1f), if (reduced) snap() else tween(OpticalMotion.MARKER_MS, easing = OpticalMotion.ease), label = "ring")
    Box(modifier.semantics(mergeDescendants = true) { contentDescription = label; progressBarRangeInfo = ProgressBarRangeInfo(progress.coerceIn(0f, 1f), 0f..1f) }
        .drawBehind {
            val pad = 10.dp.toPx(); val d = min(size.width, size.height) - pad * 2
            val b = Rect(center.x - d / 2, center.y - d / 2, center.x + d / 2, center.y + d / 2)
            orbitTrajectory(c.ink.copy(alpha = if (c.dark) .30f else .22f), b, -90f, 360f, ticks = 60, segments = 96)
            val accent = if (done) c.success else c.cobalt
            if (p > 0f) drawArc(accent, -90f, 360f * p, false, b.topLeft, b.size, style = Stroke(OpticalStroke.ring.toPx(), cap = StrokeCap.Round))
            val at = orbitPoint(b, -90f + 360f * p)
            if (done) drawCircle(c.success, 5.dp.toPx(), at) else orbitalMarker(c, at, 5.dp.toPx())
        }, contentAlignment = androidx.compose.ui.Alignment.Center) { content() }
}

