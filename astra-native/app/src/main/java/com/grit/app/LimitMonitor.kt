package com.grit.app

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import com.grit.app.nativepreview.TimesUpActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One main-thread owner for the active package, countdown, overlay and blocking action. */
internal class LimitMonitor(private val service: DistractionBlocker) {
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val line = LimitLine(service)
    private val check = Runnable { update() }
    private var enabled = emptySet<String>()
    private var session: Session? = null
    private var retryUntil = 0L
    private var lastCheck = 0L
    private var pendingBlock: String? = null
    private var lastLaunch = 0L

    // UsageStats is a historical floor, not a live timer. Anchor usage to elapsedRealtime so that
    // clock corrections and a delayed or absent ACTIVITY_RESUMED cannot extend a foreground budget.
    private class Session(val pkg: String, val reset: Long, var base: Long, var since: Long) {
        var query: Job? = null
        var queryAt = 0L
        var warned = false
        fun used(at: Long) = base + (at - since).coerceAtLeast(0)
    }

    fun configure() {
        enabled = AppLimits.enabledPackages(service)
        val packages = enabled + DistractionBlocker.INSTAGRAM + DistractionBlocker.YOUTUBE
        service.serviceInfo?.let { info ->
            if (info.packageNames?.toSet() != packages) {
                info.packageNames = packages.toTypedArray()
                service.serviceInfo = info
            }
        }
        update()
    }

    fun onWindow(pkg: String?, transition: Boolean) {
        if (enabled.isEmpty()) return
        val now = SystemClock.elapsedRealtime()
        if (!transition && pkg !in enabled && session == null) return
        if (transition || pkg != session?.pkg) retryUntil = now + 1200
        if (transition || pkg != session?.pkg || now - lastCheck >= 250) update()
    }

    fun pause() {
        handler.removeCallbacksAndMessages(null)
        pendingBlock = null
        finishSession()
    }

    fun close() {
        pause()
        scope.cancel()
    }

    private fun finishSession(now: Long = System.currentTimeMillis(), at: Long = SystemClock.elapsedRealtime()) {
        val old = session
        session = null
        line.hide()
        if (old == null) return
        old.query?.cancel()
        if (now < old.reset) AppLimits.record(service, old.pkg, now, old.used(at), flush = true)
    }

    private fun update() {
        handler.removeCallbacks(check)
        if (enabled.isEmpty() || !service.unlocked()) {
            pause()
            return
        }
        val uptime = SystemClock.uptimeMillis()
        val now = System.currentTimeMillis()
        val at = SystemClock.elapsedRealtime()
        lastCheck = at
        val pkg = service.foregroundPackage()
        if (pendingBlock != null && pkg != null && pendingBlock != pkg) cancelFallback()
        val old = session
        if (old != null && pkg == null) retryUntil = at + 1200
        // Use the same timestamp on both sides of a switch, excluding overlay teardown latency.
        if (old != null && (now >= old.reset || pkg != old.pkg || pkg !in enabled)) finishSession(now, at)
        // The narrow package filter can omit exits and recents transitions. Poll only on an
        // interactive screen with enabled limits, and briefly retry unsettled windows faster.
        fun again(delay: Long) {
            handler.postAtTime(check, uptime + delay.coerceAtLeast(1))
        }
        if (pkg == null || pkg !in enabled || !AppLimits.eligibleCached(service, pkg)) {
            again(if (at < retryUntil) 100 else 3000)
            return
        }
        val budget = AppLimits.allowance(service, pkg)
        if (budget <= 0) { finishSession(); return }
        if (AppLimits.isBlocked(service, pkg, now)) {
            finishSession()
            block(pkg)
            again(1000)
            return
        }
        if (Build.VERSION.SDK_INT < 28 || !AppLimits.usageAllowed(service)) {
            finishSession()
            again(3000)
            return
        }
        val active = session ?: Session(pkg, AppLimits.boundary(service, pkg, now),
            AppLimits.usedToday(service, pkg, now), at).also { session = it }
        val used = AppLimits.record(service, pkg, now, active.used(at), flush = false)
        val remaining = budget - used
        if (remaining <= 0) {
            line.empty()
            finishSession()
            block(pkg)
            again(1000)
            return
        }
        line.render(remaining, budget)
        if (!active.warned && remaining <= 300_000L) {
            active.warned = true
            if (AppLimits.shouldWarn(service, pkg, AppLimits.dayStart(service, now))) {
                Toast.makeText(service, "Astra · Less than 5 minutes remaining", Toast.LENGTH_SHORT).show()
            }
        }
        // The next progress update doubles as a foreground check. The final callback lands on
        // the actual deadline even if no more events arrive, without waiting for a history query.
        val interval = (budget / (132 * service.resources.displayMetrics.density)).toLong().coerceIn(250L, 1000L)
        again(minOf(interval, remaining, active.reset - now))
        if (at >= active.queryAt && active.query?.isActive != true) reconcile(active)
    }

    private fun reconcile(active: Session) {
        active.query = scope.launch {
            val sample = withContext(Dispatchers.IO) {
                val now = System.currentTimeMillis()
                val stamp = SystemClock.elapsedRealtime()
                try {
                    val usage = AppLimits.usage(service, setOf(active.pkg), now)
                    stamp to (usage[active.pkg] ?: 0L)
                } catch (e: Exception) {
                    Log.w("Shield", "Usage history unavailable, retaining live budget", e)
                    null
                }
            }
            if (session !== active) return@launch
            active.queryAt = SystemClock.elapsedRealtime() + if (sample == null) 5000L else 60_000L
            if (sample != null && sample.second > active.used(sample.first)) {
                // A delayed query must not erase time spent waiting, add overlapping intervals
                // twice, or launch Time's up over whichever app the user switched to.
                active.base = sample.second
                active.since = sample.first
                update()
            }
        }
    }

    private val fallback = Runnable {
        val pkg = pendingBlock ?: return@Runnable
        pendingBlock = null
        if (canBlock(pkg)) home()
    }

    private fun canBlock(pkg: String) = TimesUpActivity.showing != pkg && service.unlocked() &&
        AppLimits.isBlocked(service, pkg, System.currentTimeMillis()) && service.foregroundPackage() == pkg

    private fun cancelFallback() {
        handler.removeCallbacks(fallback)
        pendingBlock = null
    }

    private fun block(pkg: String) {
        val at = SystemClock.elapsedRealtime()
        if ((pendingBlock == pkg && at - lastLaunch < 900) || !canBlock(pkg)) return
        cancelFallback()
        pendingBlock = pkg
        lastLaunch = at
        try {
            service.startActivity(TimesUpActivity.intent(service, pkg))
            // Some devices silently reject a background activity launch.
            handler.postDelayed(fallback, 700)
        } catch (_: RuntimeException) {
            cancelFallback()
            if (canBlock(pkg)) home()
        }
    }

    private fun home() {
        if (service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)) {
            Toast.makeText(service, "Astra · Daily app limit reached. Keep your promise.", Toast.LENGTH_SHORT).show()
        }
    }
}
