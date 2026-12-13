package com.grit.app.parity

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.AppOpsManager
import android.app.NotificationManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import android.os.Process
import android.app.Application
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.grit.app.nativepreview.TimesUpActivity
import com.grit.app.nativepreview.data.appLimitsStore
import com.grit.app.nativepreview.platform.AppLimitsController
import kotlinx.coroutines.flow.first
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.grit.app.AppLimits
import com.grit.app.DistractionBlocker
import com.grit.app.nativepreview.data.AstraStore
import com.grit.app.nativepreview.data.LegacyImport
import com.grit.app.nativepreview.data.LocalPrefs
import com.grit.app.nativepreview.data.WebViewMigration
import com.grit.app.nativepreview.data.db.AstraDatabase
import com.grit.app.nativepreview.platform.Blockers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowAccessibilityNodeInfo
import org.robolectric.shadows.ShadowAccessibilityService
import org.robolectric.shadows.ShadowToast
import java.time.Duration
import java.util.Calendar

/** Keeps the service info the system holds for a connected accessibility service. */
@Implements(AccessibilityService::class)
class ServiceInfoShadow : ShadowAccessibilityService() {
    private var info: AccessibilityServiceInfo? = null
    @Implementation protected fun getServiceInfo(): AccessibilityServiceInfo? = info
    @Implementation protected fun setServiceInfo(i: AccessibilityServiceInfo) { info = i }
}

/** findAccessibilityNodeInfosByViewId over the test node tree, as the system resolves it for a window. */
@Implements(AccessibilityNodeInfo::class)
class ViewIdLookupShadow : ShadowAccessibilityNodeInfo() {
    @RealObject private lateinit var self: AccessibilityNodeInfo
    @Implementation protected fun findAccessibilityNodeInfosByViewId(id: String): List<AccessibilityNodeInfo> {
        val out = ArrayList<AccessibilityNodeInfo>()
        fun walk(n: AccessibilityNodeInfo?) { if (n == null) return; if (n.viewIdResourceName == id) out += n; for (i in 0 until n.childCount) walk(n.getChild(i)) }
        walk(self); return out
    }
    @Implementation protected fun findAccessibilityNodeInfosByText(text: String): List<AccessibilityNodeInfo> {
        val out = ArrayList<AccessibilityNodeInfo>()
        fun walk(n: AccessibilityNodeInfo?) {
            if (n == null) return
            if (n.contentDescription?.contains(text, ignoreCase = true) == true) out += n
            for (i in 0 until n.childCount) walk(n.getChild(i))
        }
        walk(self)
        return out
    }
}

/**
 * Same behavioural checks previously run (tests/robolectric) against the classes of the installed
 * app's DistractionBlocker and AppLimits, now against the native Kotlin ports; plus the Room import.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE, shadows = [ServiceInfoShadow::class, ViewIdLookupShadow::class])
class NativeServicesParityTest {
    private val a = "com.example.alpha"; private val b = "com.example.beta"; private val c = "com.example.unlimited"
    private val home = "com.example.launcher"; private val ig = DistractionBlocker.INSTAGRAM; private val yt = DistractionBlocker.YOUTUBE
    private lateinit var ctx: Context; private lateinit var usm: UsageStatsManager; private var now = 0L

    class TestBlocker : DistractionBlocker() {
        @Volatile var root: AccessibilityNodeInfo? = null
        override fun getRootInActiveWindow(): AccessibilityNodeInfo? = root?.let { AccessibilityNodeInfo.obtain(it) }
        fun connect() = DistractionBlocker::class.java.getDeclaredMethod("onServiceConnected").let { it.isAccessible = true; it.invoke(this) }
        fun actions(): List<Int> = (Shadow.extract<Any>(this) as ShadowAccessibilityService).globalActionsPerformed
    }

    @Before fun setUp() {
        ctx = ApplicationProvider.getApplicationContext(); usm = ctx.getSystemService(UsageStatsManager::class.java); now = System.currentTimeMillis()
        listOf(a, b, c, ig, yt).forEach { addApp(it, Intent.CATEGORY_LAUNCHER) }; addApp(home, Intent.CATEGORY_HOME, Intent.CATEGORY_LAUNCHER)
        AppLimits.keys(AppLimits.limits(ctx)).forEach { AppLimits.remove(ctx, it) }
        // Reset boundary ~1 h ago. The app store also syncs this hour from the "Daily refresh" setting:
        // set both, after the store has loaded, so no late sync changes the boundary mid-test.
        val h = (Calendar.getInstance().get(Calendar.HOUR_OF_DAY) + 23) % 24
        val store = AstraStore.get(ctx)
        val end = System.currentTimeMillis() + 5000
        while (store.state.value.loading && System.currentTimeMillis() < end) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(10) }
        runBlocking { store.updateSettings { it.copy(dailyResetHour = h) } }
        AppLimits.setResetHour(ctx, h)
        while (AppLimits.resetHour(ctx) != h && System.currentTimeMillis() < end) Thread.sleep(10)
        Thread.sleep(100); AppLimits.setResetHour(ctx, h)
        usage(true)
    }
    @After fun tearDown() { AppLimits.keys(AppLimits.limits(ctx)).forEach { AppLimits.remove(ctx, it) } }

    private fun addApp(pkg: String, vararg cats: String) {
        val cn = ComponentName(pkg, "$pkg.Main"); val pm = shadowOf(ctx.packageManager)
        pm.addActivityIfNotPresent(cn); pm.addIntentFilterForActivity(cn, IntentFilter(Intent.ACTION_MAIN).apply { cats.forEach(::addCategory) })
    }
    private fun usage(on: Boolean) = shadowOf(ctx.getSystemService(AppOpsManager::class.java))
        .setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName, if (on) AppOpsManager.MODE_ALLOWED else AppOpsManager.MODE_IGNORED)
    private fun event(pkg: String, secondsAgo: Long, type: Int) = shadowOf(usm).addEvent(pkg, now - secondsAgo * 1000, type)
    private fun window(pkg: String, viewId: String? = null, stale: Boolean = false) = AccessibilityNodeInfo.obtain().apply {
        packageName = pkg; isVisibleToUser = true
        if (viewId != null) shadowOf(this).addChild(AccessibilityNodeInfo.obtain().apply {
            packageName = pkg; viewIdResourceName = viewId; isVisibleToUser = true; if (stale) shadowOf(this).setRefreshReturnValue(false) })
    }
    private fun pump(ms: Long) { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(25) }; shadowOf(Looper.getMainLooper()).idle() }
    private fun uptime() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
    private fun blocker(fg: String) = Robolectric.setupService(TestBlocker::class.java).apply {
        serviceInfo = AccessibilityServiceInfo().apply { packageNames = arrayOf(ig, yt) }; root = window(fg); connect()
    }

    // ---------- App Limits ----------
    @Test fun limitsStoredPerAppAndValidated() {
        AppLimits.put(ctx, a, 1, true); AppLimits.put(ctx, b, 2, true)
        AppLimits.put(ctx, a, 45, false)
        assertEquals(45, AppLimits.limits(ctx).getJSONObject(a).getInt("minutes")); assertFalse(AppLimits.limits(ctx).getJSONObject(a).getBoolean("enabled"))
        assertEquals(2, AppLimits.limits(ctx).getJSONObject(b).getInt("minutes"))
        AppLimits.remove(ctx, a); assertFalse(AppLimits.limits(ctx).has(a))
        for (bad in listOf(0, 1441)) try { AppLimits.put(ctx, b, bad, true); fail("accepted $bad") } catch (_: IllegalArgumentException) {}
    }
    @Test fun essentialAppsNotEligible() {
        assertTrue(AppLimits.eligible(ctx, a)); assertFalse(AppLimits.eligible(ctx, ctx.packageName)); assertFalse(AppLimits.eligible(ctx, home))
        assertFalse(AppLimits.eligible(ctx, "com.android.settings")); assertFalse(AppLimits.eligible(ctx, "com.example.missing"))
    }
    @Test fun usageForegroundOnlyAndIndependent() {
        event(a, 600, UsageEvents.Event.ACTIVITY_RESUMED); event(a, 480, UsageEvents.Event.ACTIVITY_PAUSED)
        event(c, 480, UsageEvents.Event.ACTIVITY_RESUMED); event(c, 300, UsageEvents.Event.ACTIVITY_PAUSED)
        event(b, 300, UsageEvents.Event.ACTIVITY_RESUMED); event("android", 240, UsageEvents.Event.SCREEN_NON_INTERACTIVE); event("android", 120, UsageEvents.Event.SCREEN_INTERACTIVE)
        val u = AppLimits.usage(ctx, setOf(a, b), now)
        assertEquals(120_000L, u[a]); assertEquals(180_000L, u[b]); assertFalse(u.containsKey(c)); assertTrue(u.containsKey("@active:$b"))
    }
    private fun opened(pkg: String) = AccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED).apply { packageName = pkg }
    private fun timesUp(): List<String> {
        val out = ArrayList<String>(); val app = shadowOf(ctx as Application)
        while (true) { val i = app.nextStartedActivity ?: break
            if (i.component?.className == TimesUpActivity::class.java.name) out += i.getStringExtra(TimesUpActivity.EXTRA_PKG)!! }
        return out
    }
    private fun waitStored(key: String) {
        val end = System.currentTimeMillis() + 3000
        while (System.currentTimeMillis() < end && runBlocking { ctx.appLimitsStore.data.first() }.asMap().keys.none { it.name == key }) Thread.sleep(20)
        assertTrue("$key persisted", runBlocking { ctx.appLimitsStore.data.first() }.asMap().keys.any { it.name == key })
    }
    /** Process restart: drop every in-memory App Limits cache, so the next call reloads DataStore. */
    private fun restartProcessState() {
        val k = AppLimits::class.java
        k.getDeclaredField("cache").apply { isAccessible = true }.set(null, null)
        for (f in listOf("blockedUntil", "usedFloor", "warned")) (k.getDeclaredField(f).apply { isAccessible = true }.get(null) as MutableMap<*, *>).clear()
    }

    @Test fun exhaustedAppShowsTimesUpOtherIndependent() {
        AppLimits.put(ctx, a, 1, true); AppLimits.put(ctx, b, 2, true); event(a, 90, UsageEvents.Event.ACTIVITY_RESUMED)
        val s = blocker(a)
        try {
            pump(800)
            assertEquals(listOf(a), timesUp())
            assertTrue(AppLimits.isBlocked(ctx, a, System.currentTimeMillis())); assertFalse(AppLimits.isBlocked(ctx, b, System.currentTimeMillis()))
            assertEquals(sortedSetOf(a, b, ig, yt), s.serviceInfo.packageNames.toSortedSet())
            // b has its own budget: opening it is not blocked.
            s.root = window(b); s.onAccessibilityEvent(opened(b)); pump(400); assertTrue(timesUp().isEmpty())
        } finally { s.onDestroy() }
    }

    @Test fun everyReopenAttemptBlockedWithoutUsageQuery() {
        AppLimits.put(ctx, a, 1, true); event(a, 90, UsageEvents.Event.ACTIVITY_RESUMED)
        val s = blocker(a)
        try {
            pump(800); assertEquals(listOf(a), timesUp())
            usage(false)   // the stored block alone enforces it (no usage read needed)
            // Launcher, recents, notification and deep link all surface as a window of the app.
            repeat(4) { s.root = window(home); uptime(); s.root = window(a); s.onAccessibilityEvent(opened(a)) }
            assertEquals(List(4) { a }, timesUp())
            s.root = window(c); s.onAccessibilityEvent(opened(c)); assertTrue(timesUp().isEmpty())
        } finally { s.onDestroy() }
    }

    @Test fun blockAndUsagePersistAcrossRestart() {
        AppLimits.put(ctx, a, 1, true); event(a, 90, UsageEvents.Event.ACTIVITY_RESUMED)
        val s = blocker(a)
        try { pump(800); assertEquals(listOf(a), timesUp()) } finally { s.onDestroy() }
        waitStored("blockUntil:$a"); waitStored("usedUntil:$a")
        restartProcessState(); usage(false)
        val t = System.currentTimeMillis()
        assertTrue("blocked after restart", AppLimits.isBlocked(ctx, a, t))
        assertTrue("usage kept after restart", AppLimits.usedToday(ctx, a, t) >= 89_000L)
        val s2 = blocker(home)   // service reconnects after reboot
        try { s2.root = window(a); s2.onAccessibilityEvent(opened(a)); assertEquals(listOf(a), timesUp()) } finally { s2.onDestroy() }
    }

    @Test fun extensionInAstraUnlocksOnlyWhenSufficient() {
        AppLimits.put(ctx, a, 1, true); event(a, 90, UsageEvents.Event.ACTIVITY_RESUMED)
        val s = blocker(a)
        try {
            pump(800); assertEquals(listOf(a), timesUp())
            AppLimits.put(ctx, a, 1, true); assertTrue("same limit keeps the block", AppLimits.isBlocked(ctx, a, System.currentTimeMillis()))
            AppLimits.put(ctx, a, 2, true); assertFalse("extended above usage: unlocked", AppLimits.isBlocked(ctx, a, System.currentTimeMillis()))
            s.root = window(home); uptime(); s.root = window(a); s.onAccessibilityEvent(opened(a)); pump(800)
            assertTrue("30 s left: usable", timesUp().isEmpty())
            AppLimits.put(ctx, a, 1, true); s.root = window(home); uptime(); s.root = window(a); s.onAccessibilityEvent(opened(a)); pump(800)
            assertEquals("lowered again: blocked", listOf(a), timesUp())
            AppLimits.put(ctx, a, 1, false); assertFalse("disabled: unlocked", AppLimits.isBlocked(ctx, a, System.currentTimeMillis()))
        } finally { s.onDestroy() }
    }

    @Test fun dailyResetUnlocks() {
        AppLimits.put(ctx, a, 1, true); event(a, 90, UsageEvents.Event.ACTIVITY_RESUMED)
        val s = blocker(a)
        try { pump(800); assertEquals(listOf(a), timesUp()) } finally { s.onDestroy() }
        val t = System.currentTimeMillis(); val reset = AppLimits.nextReset(ctx, t)
        assertTrue(AppLimits.isBlocked(ctx, a, reset - 1)); assertFalse(AppLimits.isBlocked(ctx, a, reset))
        assertEquals(0L, AppLimits.usedToday(ctx, a, reset))
        // Moving the daily refresh hour to "now" must not open a fresh budget for a running block.
        AppLimits.setResetHour(ctx, Calendar.getInstance().get(Calendar.HOUR_OF_DAY))
        assertTrue("refresh-hour change does not unlock", AppLimits.isBlocked(ctx, a, System.currentTimeMillis()))
    }

    @Test fun underLimitWarnsAndUnselectedIgnored() {
        AppLimits.put(ctx, b, 2, true); event(b, 90, UsageEvents.Event.ACTIVITY_RESUMED)
        val s = blocker(b)
        try {
            pump(800); assertTrue(timesUp().isEmpty())
            assertEquals("Astra · Less than 5 minutes remaining", ShadowToast.getTextOfLatestToast())
            s.root = window(c); pump(3300); assertTrue(timesUp().isEmpty()); assertFalse(s.actions().contains(AccessibilityService.GLOBAL_ACTION_HOME))
        } finally { s.onDestroy() }
        assertFalse(AppLimits.connected())
    }

    @Test fun permissionsReported() = runBlocking {
        AppLimits.put(ctx, a, 30, true)
        var st = AppLimitsController.state(ctx); assertTrue(st.usageAccess); assertFalse(st.accessibility); assertFalse(st.serviceConnected)
        usage(false); st = AppLimitsController.state(ctx); assertFalse(st.usageAccess); assertEquals(null, st.limits.single().usedSeconds)
        android.provider.Settings.Secure.putString(ctx.contentResolver, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            "${ctx.packageName}/${DistractionBlocker::class.java.name}")
        val s = blocker(home)
        try { st = AppLimitsController.state(ctx); assertTrue(st.accessibility); assertTrue(st.serviceConnected); assertTrue(Blockers.serviceEnabled(ctx)) }
        finally { s.onDestroy() }
    }

    // ---------- Reels / Shorts blocker ----------
    @Test fun reelsAndShortsBlockedFeedsNot() {
        val s = blocker(ig)
        try {
            // Each step: neutral window first, so trailing re-checks never see the next step's view.
            fun step(w: AccessibilityNodeInfo) { s.root = window(c); uptime(); s.root = w; s.onAccessibilityEvent(null) }
            step(window(ig, "$ig:id/feed_tab")); assertTrue(s.actions().isEmpty())
            step(window(ig, "$ig:id/clips_viewer_view_pager")); assertEquals(listOf(AccessibilityService.GLOBAL_ACTION_BACK), s.actions())
            step(window(yt, "$yt:id/reel_watch_fragment_root")); assertEquals(2, s.actions().size)
            step(window(yt, "$yt:id/watch_player")); assertEquals("normal videos untouched", 2, s.actions().size)
            step(window(c, "$ig:id/clips_viewer_view_pager")); assertEquals("other packages ignored", 2, s.actions().size)
        } finally { s.onDestroy() }
    }
    @Test fun staleNodesNeverTriggerBack() {
        val s = blocker(ig)
        try {
            s.root = window(ig, "$ig:id/clips_viewer_view_pager", stale = true); s.onAccessibilityEvent(null); uptime()
            assertTrue("detached Reels node ignored", s.actions().isEmpty())
            s.root = window(yt, "$yt:id/shorts_container").also { shadowOf(it).setRefreshReturnValue(false) }; s.onAccessibilityEvent(null); uptime()
            assertTrue("closed window ignored", s.actions().isEmpty())
        } finally { s.onDestroy() }
    }
    @Test fun backGuardAndTrailingRecheck() {
        val s = blocker(yt)
        try {
            s.root = window(yt, "$yt:id/reel_watch_fragment_root")
            repeat(5) { s.onAccessibilityEvent(null) }                      // burst of events while scrolling Shorts
            assertEquals("one BACK per guard window", 1, s.actions().size)
            uptime(); assertEquals("BACK swallowed: re-checked and repeated", 2, s.actions().size)
            s.root = window(yt, "$yt:id/home_feed"); uptime(); val n = s.actions().size
            // Shorts opened from the feed without any further accessibility event: caught by the trailing re-check.
            s.onAccessibilityEvent(null); s.root = window(yt, "$yt:id/reel_player_page_container"); uptime()
            assertEquals(n + 1, s.actions().size)
            s.root = window(c); uptime(); uptime(); val m = s.actions().size; uptime(); assertEquals("re-checks stop outside the apps", m, s.actions().size)
        } finally { s.onDestroy() }
    }
    @Test fun reconnectKeepsBlocking() {
        val s = blocker(ig); s.onDestroy()
        val s2 = blocker(ig)
        try { s2.root = window(ig, "$ig:id/clips_viewer_container"); s2.onAccessibilityEvent(null); assertEquals(listOf(AccessibilityService.GLOBAL_ACTION_BACK), s2.actions()) }
        finally { s2.onDestroy() }
    }
    @Test fun reelsShortsIndependentOfAppLimits() {
        AppLimits.put(ctx, ig, 30, true); event(ig, 90, UsageEvents.Event.ACTIVITY_RESUMED)
        val s = blocker(ig)
        try {
            pump(600)
            s.root = window(ig, "$ig:id/clips_viewer_view_pager"); s.onAccessibilityEvent(opened(ig))
            assertEquals("Reels blocked while the Instagram limit is not reached", listOf(AccessibilityService.GLOBAL_ACTION_BACK), s.actions())
            assertTrue(timesUp().isEmpty())
            Blockers.setEnabled(ctx, instagram = true, enabled = false); AppLimits.put(ctx, ig, 1, true); uptime()
            s.root = window(home); uptime(); s.root = window(ig, "$ig:id/clips_viewer_view_pager"); s.onAccessibilityEvent(opened(ig)); pump(800)
            assertTrue("limit reached with the Reels blocker off: Time's up only", timesUp().let { it.isNotEmpty() && it.all { p -> p == ig } })
            assertEquals(1, s.actions().count { it == AccessibilityService.GLOBAL_ACTION_BACK })
        } finally { s.onDestroy(); Blockers.setEnabled(ctx, instagram = true, enabled = true) }
    }
    @Test fun switchMarkersRespectedAndIndependent() {
        Blockers.setEnabled(ctx, instagram = true, enabled = false)
        assertEquals(Blockers.State(instagram = false, youtube = true), Blockers.read(ctx))
        val s = blocker(ig)
        try {
            s.root = window(ig, "$ig:id/reel_viewer_fragment"); uptime(); s.onAccessibilityEvent(null); assertTrue(s.actions().isEmpty())
            s.root = window(c); uptime(); s.root = window(yt, "$yt:id/shorts_container"); s.onAccessibilityEvent(null)
            assertEquals(listOf(AccessibilityService.GLOBAL_ACTION_BACK), s.actions())
            Blockers.setEnabled(ctx, instagram = true, enabled = true)
            s.root = window(c); uptime(); s.root = window(ig, "$ig:id/reel_viewer_fragment"); s.onAccessibilityEvent(null)
            assertEquals("switching back on applies at once", 2, s.actions().size)
        } finally { s.onDestroy(); Blockers.setEnabled(ctx, instagram = true, enabled = true) }
        assertEquals(null, ctx.getSystemService(NotificationManager::class.java).getNotificationChannel(Blockers.INSTAGRAM))
    }

    // The tests below run the bound service without launching Astra's activity. Advance Android's
    // monotonic clock independently of UsageStats, including intervals with no events at all.
    private fun bars(s: TestBlocker) =
        Shadow.extract<org.robolectric.shadows.ShadowWindowManagerImpl>(
            s.getSystemService(android.view.WindowManager::class.java)
        ).views.filterIsInstance<com.grit.app.LimitLine.Bar>()

    private fun advance(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @Test fun deadlineAndLineUseTheSameBudgetWithoutAnActiveUsageEvent() {
        AppLimits.put(ctx, a, 1, true)
        event(a, 70, UsageEvents.Event.ACTIVITY_RESUMED)
        event(a, 40, UsageEvents.Event.ACTIVITY_PAUSED)
        val s = blocker(a)
        try {
            pump(600)
            val bar = bars(s).single()
            assertEquals(.5f, bar.fraction, .01f)
            advance(10_000)
            assertEquals(1f / 3, bar.fraction, .01f)
            repeat(5) { s.onAccessibilityEvent(opened(a)) }
            assertTrue(bars(s).single() === bar)
            advance(19_999)
            assertTrue(timesUp().isEmpty())
            advance(1)
            assertEquals(listOf(a), timesUp())
            assertEquals(0f, bar.fraction, 0f)
            assertTrue(bars(s).isEmpty())
            assertTrue(AppLimits.isBlocked(ctx, a, System.currentTimeMillis()))
        } finally { s.onDestroy() }
    }

    @Test fun rapidSwitchesNoCrossChargeNoStaleBlockOrDuplicateWindow() {
        AppLimits.put(ctx, a, 1, true)
        AppLimits.put(ctx, b, 2, true)
        val s = blocker(a)
        try {
            assertEquals(1f, bars(s).single().fraction, 0f)
            var expectedA = 0L
            var expectedB = 0L
            var startA = android.os.SystemClock.elapsedRealtime()
            repeat(5) {
                advance(2000)
                s.root = window(b)
                val startB = android.os.SystemClock.elapsedRealtime()
                s.onAccessibilityEvent(opened(b))
                expectedA += startB - startA
                advance(1000)
                s.root = window(home)
                expectedB += android.os.SystemClock.elapsedRealtime() - startB
                s.onAccessibilityEvent(opened(home))
                assertTrue(bars(s).isEmpty())
                advance(2000)
                s.root = window(a)
                startA = android.os.SystemClock.elapsedRealtime()
                s.onAccessibilityEvent(AccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED).apply { packageName = a })
                assertEquals(1, bars(s).size)
            }
            // Creating a synthetic event may advance the Robolectric clock by one millisecond.
            assertEquals(expectedA.toDouble(), AppLimits.usedToday(ctx, a, System.currentTimeMillis()).toDouble(), 5.0)
            assertEquals(expectedB.toDouble(), AppLimits.usedToday(ctx, b, System.currentTimeMillis()).toDouble(), 5.0)
            advance(49_500)
            s.root = window(b)
            s.onAccessibilityEvent(opened(b))
            advance(1500)
            assertTrue(timesUp().isEmpty())
            assertTrue(bars(s).single().fraction > .9f)
            s.root = window(a)
            s.onAccessibilityEvent(opened(a))
            advance(500)
            assertEquals(listOf(a), timesUp())
            s.root = window(b)
            s.onAccessibilityEvent(opened(b))
            advance(1000)
            assertFalse(s.actions().contains(AccessibilityService.GLOBAL_ACTION_HOME))
        } finally { s.onDestroy() }
        assertTrue(bars(s).isEmpty())
    }

    @Test fun lockSuspendsAndUnlockRestoresRemainingTime() {
        AppLimits.put(ctx, a, 1, true)
        val s = blocker(a)
        val lock = shadowOf(ctx.getSystemService(android.app.KeyguardManager::class.java))
        try {
            advance(10_000)
            lock.setKeyguardLocked(true)
            ctx.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
            advance(90_000)
            assertTrue(bars(s).isEmpty())
            assertTrue(timesUp().isEmpty())
            ctx.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON))
            advance(2000)
            assertTrue(bars(s).isEmpty())
            lock.setKeyguardLocked(false)
            ctx.sendBroadcast(Intent(Intent.ACTION_USER_PRESENT))
            advance(1)
            assertEquals(5f / 6, bars(s).single().fraction, .001f)
            advance(49_999)
            assertEquals(listOf(a), timesUp())
        } finally { lock.setKeyguardLocked(false); s.onDestroy() }
    }

    @Test fun replacingServiceResumesOnceAndIgnoresLateDetachAndOldQueries() {
        AppLimits.put(ctx, a, 1, true)
        val first = blocker(a)
        advance(20_000)
        val second = blocker(a)
        try {
            first.onDestroy()
            second.connect()
            assertEquals(2f / 3, bars(second).single().fraction, .001f)
            val left = 60_000L - AppLimits.usedToday(ctx, a, System.currentTimeMillis())
            advance(left - 1)
            assertTrue(timesUp().isEmpty())
            advance(1)
            assertEquals(listOf(a), timesUp())
        } finally { second.onDestroy() }
        assertFalse(AppLimits.connected())
        assertTrue(bars(second).isEmpty())
    }

    @Test fun recheckTransientRootSilentNavigationAndPerAppGuard() {
        val s = blocker(ig)
        try {
            s.root = null
            s.onAccessibilityEvent(opened(ig))
            s.root = window(ig, "$ig:id/clips_viewer_root")
            advance(200)
            assertEquals(1, s.actions().size)
            s.root = window(yt, "$yt:id/shorts_player_container")
            s.onAccessibilityEvent(opened(yt))
            assertEquals(2, s.actions().size)
            s.root = window(yt, "$yt:id/shorts_tab")
            advance(4500)
            assertEquals("navigation alone is safe", 2, s.actions().size)
            val compact = window(yt, "$yt:id/reel_like_button")
            s.root = compact
            advance(2100)
            assertEquals("one control alone is insufficient", 2, s.actions().size)
            shadowOf(compact).addChild(AccessibilityNodeInfo.obtain().apply {
                packageName = yt; isVisibleToUser = true; viewIdResourceName = "$yt:id/reel_comment_button"
            })
            for (i in 1..21) {
                if (s.actions().size != 2) break
                advance(100)
            }
            assertEquals(3, s.actions().size)
            s.root = window(yt, "$yt:id/home_feed")
            advance(2000)
            assertEquals(3, s.actions().size)
        } finally { s.onDestroy() }
    }

    @Test fun selectedDestinationAndLiveControlsRequiredForVirtualPlayers() {
        val s = blocker(yt)
        try {
            val page = window(yt)
            fun button(label: String, selected: Boolean = false) {
                shadowOf(page).addChild(AccessibilityNodeInfo.obtain().apply {
                    packageName = yt
                    contentDescription = label
                    isClickable = true
                    isSelected = selected
                    isVisibleToUser = true
                })
            }
            button("Shorts")
            button("Like, 100 likes")
            button("Dislike")
            s.root = page
            s.onAccessibilityEvent(opened(yt))
            assertTrue("A normal video has Like, Dislike and a navigation tab", s.actions().isEmpty())
            button("Shorts, Tab 2 of 5", selected = true)
            s.onAccessibilityEvent(opened(yt))
            assertEquals(listOf(AccessibilityService.GLOBAL_ACTION_BACK), s.actions())
        } finally { s.onDestroy() }
    }

    @Test fun lostWindowAtDeadlineAndPartialUsageAfterRestart() {
        AppLimits.put(ctx, a, 1, true)
        val first = blocker(a)
        advance(25_000)
        first.onDestroy()
        // Use the actual endpoint, including time advanced by Robolectric during window setup.
        val saved = AppLimits.usedToday(ctx, a, System.currentTimeMillis())
        assertTrue(saved in 25_000L..25_005L)
        // A synchronous settings write waits for the previous connection's final checkpoint.
        AppLimits.put(ctx, b, 2, true)
        restartProcessState()
        assertEquals(saved, AppLimits.usedToday(ctx, a, System.currentTimeMillis()))
        val s = blocker(a)
        try {
            assertEquals(35f / 60, bars(s).single().fraction, .001f)
            advance(60_000L - saved - 2)
            assertTrue(timesUp().isEmpty())
            s.root = null
            advance(2)
            assertTrue(AppLimits.isBlocked(ctx, a, System.currentTimeMillis()))
            assertTrue(timesUp().isEmpty())
            s.root = window(a)
            advance(110)
            assertEquals(listOf(a), timesUp())
            AppLimits.remove(ctx, a)
            advance(2000)
            assertTrue(timesUp().isEmpty())
            assertTrue(s.actions().isEmpty())
            assertTrue(bars(s).isEmpty())
        } finally { s.onDestroy() }
    }

    // ---------- Room migration ----------
    @Test fun legacyImportTransactionalAndIdempotent() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ctx, AstraDatabase::class.java).allowMainThreadQueries().build(); val dao = db.dao()
        val prefs = LocalPrefs.get(ctx)
        val doc = """{"version":1,"commitments":[{"id":"c1","name":"Study","dailyTargetSeconds":3600,"durationDays":2,"trackingType":"DURATION",
            "startDate":"2026-12-10","endDate":"2026-12-11","createdAt":1}],"dayRecords":[
            {"id":"c1_2026-12-10","commitmentId":"c1","date":"2026-12-10","targetSeconds":3600,"elapsedSeconds":3600,"status":"DONE","completedAt":2},
            {"id":"c1_2026-12-11","commitmentId":"c1","date":"2026-12-11","targetSeconds":3600,"elapsedSeconds":12.5,"status":"PARTIAL"}],
            "timerState":{"id":"current","commitmentId":"c1","dayDate":"2026-12-11","status":"paused","baselineSeconds":0,"accumulatedSeconds":12.5,"runStartedAt":null},
            "settings":{"id":"app","theme":"dark","notificationsEnabled":false,"hasOnboarded":true,"reminderSound":true,"reminderVibration":false,"reminderFrequency":"EVERY_9H","dailyResetHour":4}}"""
        val r = LegacyImport.import(doc, dao, prefs)
        assertEquals(1, r.commitments); assertEquals(2, r.dayRecords); assertTrue(r.timer)
        LegacyImport.import(doc, dao, prefs)                                   // idempotent
        assertEquals(1, dao.commitmentCount()); assertEquals(2, dao.dayRecordCount()); assertEquals(12.5, dao.timer()!!.accumulatedSeconds, 0.0)
        val s = prefs.readSettings()!!; assertEquals("dark", s.theme); assertEquals("EVERY_1H", s.reminderFrequency); assertEquals(4, s.dailyResetHour)
        try { LegacyImport.import(doc.replace("\"PARTIAL\"", "\"BOGUS\"").replace("c1_2026-12-10", "x"), dao, prefs); fail() } catch (_: LegacyImport.InvalidExport) {}
        assertEquals(2, dao.dayRecordCount())                                   // invalid document wrote nothing
        db.close()
    }

    /** Launcher entry keeps the installed app's component name, so home-screen icons survive the update. */
    @Test fun launcherComponentMatchesInstalledApp() {
        val launch = android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER).setPackage(ctx.packageName)
        val r = ctx.packageManager.queryIntentActivities(launch, 0).map { it.activityInfo }
        assertEquals(listOf("com.grit.app.MainActivity"), r.map { it.name })
        assertEquals("com.grit.app.nativepreview.MainActivity", r.single().targetActivity)
    }

    /** Output of webview-migration.js on the original app's storage (parity/migration-test.js) → Room + prefs. */
    @Test fun webViewDumpImportsDataAndLocalStorage() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ctx, AstraDatabase::class.java).allowMainThreadQueries().build(); val dao = db.dao()
        val prefs = LocalPrefs.get(ctx)
        val raw = javaClass.getResourceAsStream("/webview-dump.json")!!.bufferedReader().use { it.readText() }
        WebViewMigration.apply(raw, dao, prefs)
        WebViewMigration.apply(raw, dao, prefs)                                 // idempotent
        assertEquals(2, dao.commitmentCount()); assertEquals(8, dao.dayRecordCount())
        val expected = org.json.JSONObject(raw).getJSONObject("export").getJSONObject("timerState")   // ids are regenerated by the Node test
        val t = dao.timer()!!; assertEquals(expected.getString("commitmentId"), t.commitmentId); assertEquals(20.25, t.accumulatedSeconds, 0.0)
        val s = prefs.readSettings()!!; assertEquals("dark", s.theme); assertTrue(s.hasOnboarded); assertEquals(4, s.dailyResetHour)
        assertEquals("Tester", prefs.userName); assertEquals("dark", prefs.themeCache)
        prefs.appearance.value.let { assertFalse(it.haptics); assertTrue(it.motion) }
        prefs.progress.value.let { assertEquals(14, it.period); assertFalse(it.graph) }
        try { WebViewMigration.apply("""{"status":"error:blocked"}""", dao, prefs); fail() } catch (_: IllegalStateException) {}
        db.close()
    }
}
