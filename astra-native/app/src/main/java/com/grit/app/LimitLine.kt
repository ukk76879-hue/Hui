package com.grit.app

import android.accessibilityservice.AccessibilityService
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import kotlin.math.roundToInt

/** Same slim green line as the focus timer. Owned by the accessibility connection, never an activity. */
internal class LimitLine(private val service: AccessibilityService) {
    private val wm = service.getSystemService(WindowManager::class.java)
    private var line: Bar? = null
    private fun dp(value: Int) = (value * service.resources.displayMetrics.density).roundToInt()

    fun render(remaining: Long, limit: Long) {
        val fraction = (remaining.toDouble() / limit).coerceIn(0.0, 1.0).toFloat()
        line?.takeIf { it.isAttachedToWindow }?.let { it.update(fraction); return }
        hide()
        val bar = Bar(service)
        bar.update(fraction)
        val params = WindowManager.LayoutParams(
            dp(132), dp(4), WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(24)
        }
        try {
            wm.addView(bar, params)
            line = bar
        } catch (e: RuntimeException) {
            // Window tokens can be unavailable briefly during a rebind. Retry on the next tick.
            Log.w("Shield", "Unable to attach remaining time line", e)
        }
    }

    fun empty() { line?.update(0f) }

    fun hide() {
        val bar = line ?: return
        line = null
        try { wm.removeViewImmediate(bar) } catch (_: IllegalArgumentException) { /* already detached */ }
    }

    internal class Bar(service: AccessibilityService) : View(service) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        var fraction = 0f
            private set
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        fun update(value: Float) {
            val changed = (width * value).roundToInt() != (width * fraction).roundToInt()
            fraction = value
            if (changed) invalidate()
        }
        override fun onDraw(canvas: Canvas) {
            val radius = height * .5f
            paint.color = 0x9918201B.toInt()
            canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), radius, radius, paint)
            paint.color = 0xff22C55E.toInt()
            canvas.drawRoundRect(0f, 0f, width * fraction, height.toFloat(), radius, radius, paint)
        }
    }
}
