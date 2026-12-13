package com.grit.app

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.telecom.TelecomManager
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.grit.app.nativepreview.data.appLimitsStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.util.Calendar
import java.util.concurrent.Executors

/**
 * Per-package daily limits, enforced strictly by the existing DistractionBlocker accessibility
 * service (its package filter is widened only for enabled limits):
 *  - foreground usage comes from UsageStats events since the daily reset boundary; the highest
 *    value seen before the next reset is also kept per app (`usedUntil:<pkg>`), so a usage-history
 *    gap after a reboot can never lower it;
 *  - when an app reaches its limit it is blocked until the next reset boundary (`blockUntil:<pkg>`,
 *    persisted): every window it opens — launcher, recents, notification, deep link — shows the
 *    Time's up screen at once, without waiting for a usage query;
 *  - a block ends only when the limit is raised above today's usage, disabled or removed in
 *    Astra › Shield › App Limits, or at that reset time. Changing the daily refresh hour applies
 *    from the next reset, so it can neither shorten nor extend a running block;
 *  - LimitMonitor keeps one live foreground session and merges it with usage history.
 * Storage: DataStore `grit_app_limits_v1`, cached in memory for the service's synchronous checks.
 */
object AppLimits {
    private val K_LIMITS = stringPreferencesKey("limits")
    private val K_RESET = intPreferencesKey("resetHour")
    private fun kBlocked(pkg: String) = longPreferencesKey("blockUntil:$pkg")
    private fun kUsed(pkg: String) = stringPreferencesKey("usedUntil:$pkg")
    private const val PERSIST_STEP_MS = 15_000L
    private val MAIN = Handler(Looper.getMainLooper())
    @Volatile private var current: DistractionBlocker? = null

    // Submit updates in the same order as the synchronized in-memory mutations. An old async
    // checkpoint must never undo a later reset, removal or extension. Only settings callers wait.
    private val writer = Executors.newSingleThreadExecutor()
    private fun save(c: Context, edit: (MutablePreferences) -> Unit) = c.applicationContext.let { app ->
        writer.submit {
            try {
                runBlocking { app.appLimitsStore.edit { edit(it) } }
            } catch (e: java.io.IOException) {
                android.util.Log.e("Shield", "Cannot persist app limits", e)
                throw e
            }
        }
    }

    @Volatile private var cache: JSONObject? = null
    @Volatile private var resetHourCache = 0
    private val warned = HashMap<String, Long>()
    /** pkg → time the block ends (the reset boundary after it started). */
    private val blockedUntil = HashMap<String, Long>()
    /** pkg → [valid until (reset boundary), highest usage ms seen before it, last persisted ms]. */
    private val usedFloor = HashMap<String, LongArray>()

    private val eligibleCache = HashMap<String, Pair<Long, Boolean>>()

    private fun ensure(c: Context) {
        if (cache != null) return
        synchronized(this) {
            if (cache != null) return
            val p = runBlocking { c.applicationContext.appLimitsStore.data.first() }
            resetHourCache = p[K_RESET] ?: 0
            p.asMap().forEach { (k, v) ->
                val n = k.name
                when {
                    n.startsWith("warnDay:") && v is Long -> warned[n] = v
                    n.startsWith("blockUntil:") && v is Long -> blockedUntil[n.removePrefix("blockUntil:")] = v
                    n.startsWith("usedUntil:") && v is String -> v.split(':').mapNotNull { it.toLongOrNull() }.takeIf { it.size == 2 }
                        ?.let { (until, ms) -> usedFloor[n.removePrefix("usedUntil:")] = longArrayOf(until, ms, ms) }
                }
            }
            cache = runCatching { JSONObject(p[K_LIMITS] ?: "{}") }.getOrDefault(JSONObject())
        }
    }

    @Synchronized fun limits(c: Context): JSONObject { ensure(c); return JSONObject(cache.toString()) }
    /** Read-only view for the service's checks (no JSON copy; writers replace the whole object). */
    private fun view(c: Context): JSONObject { ensure(c); return cache!! }
    internal fun enabledPackages(c: Context): Set<String> {
        val o = view(c)
        return o.keys().asSequence().filter { o.optJSONObject(it)?.optBoolean("enabled") == true }.toSet()
    }
    internal fun allowance(c: Context, pkg: String): Long =
        (view(c).optJSONObject(pkg)?.takeIf { it.optBoolean("enabled") }?.optInt("minutes") ?: 0) * 60_000L
    fun resetHour(c: Context): Int { ensure(c); return resetHourCache }

    @Synchronized fun put(c: Context, pkg: String, minutes: Int, enabled: Boolean) {
        require(eligible(c, pkg) && minutes in 1..1440) { "Choose an eligible app and a limit from 1 to 1440 minutes." }
        ensure(c); val all = JSONObject(cache.toString()).put(pkg, JSONObject().put("minutes", minutes).put("enabled", enabled))
        val unblock = !enabled || minutes * 60_000L > usedToday(c, pkg, System.currentTimeMillis())
        save(c) {
            it[K_LIMITS] = all.toString()
            if (unblock) { it.remove(kBlocked(pkg)); it.remove(longPreferencesKey("warnDay:$pkg")) }
        }.get()
        cache = all
        // Raising the limit above today's usage (or disabling it) unlocks the app immediately.
        if (unblock) { blockedUntil.remove(pkg); warned.remove("warnDay:$pkg") }
        changed()
    }
    @Synchronized fun remove(c: Context, pkg: String) {
        ensure(c)
        val all = JSONObject(cache.toString()).apply { remove(pkg) }
        save(c) {
            it[K_LIMITS] = all.toString()
            it.remove(kBlocked(pkg))
            it.remove(kUsed(pkg))
            it.remove(longPreferencesKey("warnDay:$pkg"))
        }.get()
        cache = all
        blockedUntil.remove(pkg)
        usedFloor.remove(pkg)
        warned.remove("warnDay:$pkg")
        changed()
    }
    @Synchronized fun setResetHour(c: Context, hour: Int) {
        require(hour in 0..23) { "Invalid reset hour" }
        ensure(c)
        if (resetHourCache == hour) return
        resetHourCache = hour
        save(c) { it[K_RESET] = hour }
        changed()
    }

    fun usageAllowed(c: Context): Boolean {
        val a = c.getSystemService(AppOpsManager::class.java) ?: return false
        @Suppress("DEPRECATION")
        return a.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName) == AppOpsManager.MODE_ALLOWED
    }
    fun connected() = current != null
    internal fun attach(service: DistractionBlocker) {
        if (current !== service) current?.disconnect()
        current = service
    }
    internal fun detach(service: DistractionBlocker) {
        if (current === service) current = null
    }
    private fun changed() { MAIN.post { current?.limitsChanged() } }
    fun accessibilityEnabled(c: Context): Boolean {
        val s = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return s.split(":").any { v -> ComponentName.unflattenFromString(v)?.let { it.packageName == c.packageName && it.className == DistractionBlocker::class.java.name } == true }
    }
    /** Launchable apps only; never Astra, the launcher, Settings, the phone/dialer, permission and installer UIs, or emergency apps. */
    fun eligible(c: Context, p: String?): Boolean {
        if (p == null || p == c.packageName || p == "android" || p.startsWith("com.android.systemui") || p == "com.android.settings" ||
            p.contains("permissioncontroller") || p.contains("packageinstaller") || p.contains("emergency") || p.contains("cellbroadcast") ||
            p == "com.android.phone" || p == "com.android.server.telecom" || p == "com.google.android.apps.safetyhub") return false
        val pm = c.packageManager
        if (pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0).any { it.activityInfo.packageName == p }) return false
        try { if (p == c.getSystemService(TelecomManager::class.java)?.defaultDialerPackage) return false } catch (_: Exception) {}
        return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).any { it.activityInfo.packageName == p }
    }
    /** [eligible] for the enforcement path (package-manager queries cached for a minute). */
    internal fun eligibleCached(c: Context, p: String): Boolean = synchronized(eligibleCache) {
        val now = SystemClock.elapsedRealtime()
        eligibleCache[p]?.takeIf { now - it.first < 60_000L }?.second ?: eligible(c, p).also { eligibleCache[p] = now to it }
    }
    fun dayStart(c: Context, now: Long): Long {
        val d = Calendar.getInstance(); d.timeInMillis = now
        d.set(Calendar.HOUR_OF_DAY, resetHour(c).coerceIn(0, 23)); d.set(Calendar.MINUTE, 0); d.set(Calendar.SECOND, 0); d.set(Calendar.MILLISECOND, 0)
        if (d.timeInMillis > now) d.add(Calendar.DAY_OF_MONTH, -1)
        return d.timeInMillis
    }
    /** Next reset boundary after [now]. */
    fun nextReset(c: Context, now: Long): Long {
        val d = Calendar.getInstance(); d.timeInMillis = dayStart(c, now); d.add(Calendar.DAY_OF_MONTH, 1); return d.timeInMillis
    }

    /** Foreground intervals since the reset boundary, excluding screen-off/locked time. "@active:<pkg>" marks the current app. */
    fun usage(c: Context, packages: Set<String>, now: Long): Map<String, Long> {
        check(Build.VERSION.SDK_INT >= 28) { "App limits require Android 9 or later" }
        check(usageAllowed(c)) { "Usage access is not granted" }
        val start = dayStart(c, now); val from = start - 86_400_000L
        val events = c.getSystemService(UsageStatsManager::class.java).queryEvents(from, now) ?: throw IllegalStateException("Usage history unavailable")
        val out = HashMap<String, Long>(); var active: String? = null; var activity: String? = null; var previous = from; var screen = true; var unlocked = true
        val e = UsageEvents.Event()
        fun add(a: String?, visible: Boolean, f: Long, t: Long) { if (visible && a != null && a in packages && t > f) out[a] = (out[a] ?: 0L) + t - f }
        while (events.hasNextEvent()) {
            events.getNextEvent(e); val ts = maxOf(previous, minOf(now, e.timeStamp))
            add(active, screen && unlocked, maxOf(start, previous), ts); previous = ts
            when (e.eventType) {
                1 -> { active = e.packageName; activity = e.className }
                // Android can resume the next activity before reporting the previous one's pause.
                2, 23 -> if (active == e.packageName && (activity == null || e.className == null || activity == e.className)) active = null
                15 -> screen = true; 16 -> screen = false
                17 -> unlocked = false; 18 -> unlocked = true
                26, 27 -> active = null
            }
        }
        add(active, screen && unlocked, maxOf(start, previous), now)
        if (active != null && screen && unlocked && active in packages) out["@active:$active"] = 1L
        return out
    }
    fun keys(o: JSONObject): Set<String> = o.keys().asSequence().toSet()

    /** Today's usage of [pkg]: the [queried] value or the highest value recorded since the last reset, whichever is larger. */
    @Synchronized fun usedToday(c: Context, pkg: String, now: Long, queried: Long = 0L): Long {
        ensure(c); val f = usedFloor[pkg]
        return if (f != null && now < f[0]) maxOf(f[1], queried) else queried
    }
    /** End of the running block of [pkg], or null when it is not blocked. */
    @Synchronized fun blockedUntil(c: Context, pkg: String, now: Long): Long? {
        ensure(c)
        val l = cache?.optJSONObject(pkg) ?: return null
        val until = blockedUntil[pkg] ?: return null
        return until.takeIf { l.optBoolean("enabled") && now < it && l.optInt("minutes") * 60_000L <= usedToday(c, pkg, now) }
    }
    fun isBlocked(c: Context, pkg: String, now: Long): Boolean = blockedUntil(c, pkg, now) != null
    /** Update the floor and the block together, including on a deadline with no UsageStats event. */
    @Synchronized internal fun record(c: Context, pkg: String, now: Long, measured: Long, flush: Boolean): Long {
        val limit = allowance(c, pkg)
        if (limit <= 0) return 0
        val f = usedFloor[pkg]?.takeIf { now < it[0] } ?: longArrayOf(nextReset(c, now), 0L, -1L)
        val ms = maxOf(f[1], measured)
        val exhausted = ms >= limit
        val newBlock = exhausted && blockedUntil[pkg] != f[0]
        if (exhausted) blockedUntil[pkg] = f[0]
        f[1] = ms
        if (newBlock || (ms != f[2] && (flush || f[2] < 0 || ms - f[2] >= PERSIST_STEP_MS))) {
            val until = f[0]
            f[2] = ms
            save(c) {
                it[kUsed(pkg)] = "$until:$ms"
                if (exhausted) it[kBlocked(pkg)] = until
            }
        }
        usedFloor[pkg] = f
        return ms
    }

    @Synchronized internal fun boundary(c: Context, pkg: String, now: Long): Long =
        usedFloor[pkg]?.get(0)?.takeIf { it > now } ?: nextReset(c, now)

    @Synchronized internal fun shouldWarn(c: Context, pkg: String, day: Long): Boolean {
        val key = "warnDay:$pkg"
        if (warned[key] == day) return false
        warned[key] = day
        save(c) { it[longPreferencesKey(key)] = day }
        return true
    }
}
