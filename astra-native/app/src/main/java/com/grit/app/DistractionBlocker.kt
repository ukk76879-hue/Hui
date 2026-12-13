package com.grit.app

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.grit.app.nativepreview.platform.Blockers

/** Android owns the binding and restores it after unlock/reboot. No dependency on MainActivity. */
open class DistractionBlocker : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var monitor: LimitMonitor? = null
    private var screenOff = false
    private var waitingForUnlock = false
    private val lastBack = mutableMapOf<String, Long>()
    private var lastScan = 0L
    private var settleUntil = 0L
    private val recheck = Runnable { inspect() }
    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            screenOff = intent.action == Intent.ACTION_SCREEN_OFF
            if (screenOff) {
                handler.removeCallbacks(recheck)
                monitor?.pause()
            } else {
                monitor?.configure()
                scanTransition()
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        disconnect()
        AppLimits.attach(this)
        lastBack.clear()
        Blockers.invalidate()
        screenOff = false
        monitor = LimitMonitor(this)
        // These are protected system broadcasts. Do not wake the phone for a countdown.
        registerReceiver(screen, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        })
        limitsChanged()
        scanTransition()
    }

    internal fun limitsChanged() { monitor?.configure() }
    internal fun unlocked() = !screenOff && getSystemService(PowerManager::class.java).isInteractive &&
        !getSystemService(KeyguardManager::class.java).isKeyguardLocked

    // The active root can disappear temporarily during a deep link, recents animation or dialog.
    // Only fall back to the focused application window, never a background window.
    private fun activeRoot(): AccessibilityNodeInfo? = try {
        rootInActiveWindow ?: windows.firstOrNull {
            it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isFocused && it.isActive
        }?.root
    } catch (_: IllegalStateException) { null }

    internal fun foregroundPackage() = activeRoot()?.takeIf(::fresh)?.packageName?.toString()

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val limits = monitor ?: return
        if (screenOff) return
        val pkg = event?.packageName?.toString()
        val transition = event == null || event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED
        limits.onWindow(pkg, transition)
        if (pkg != null && pkg != INSTAGRAM && pkg != YOUTUBE) return
        val now = SystemClock.uptimeMillis()
        settleUntil = now + 1800L
        // Coalesce scrolling/content bursts without postponing the check indefinitely.
        if (transition || now - lastScan >= 100L) inspect()
        else schedule(lastScan + 100L - now)
    }

    private fun scanTransition() {
        settleUntil = SystemClock.uptimeMillis() + 1800L
        inspect()
    }

    private fun schedule(delay: Long) {
        handler.removeCallbacks(recheck)
        handler.postDelayed(recheck, delay.coerceAtLeast(1))
    }

    private fun inspect() {
        handler.removeCallbacks(recheck)
        if (monitor == null || screenOff) return
        val now = SystemClock.uptimeMillis()
        lastScan = now
        if (!unlocked()) {
            waitingForUnlock = true
            if (now < settleUntil) schedule(250)
            return
        }
        if (waitingForUnlock) {
            waitingForUnlock = false
            monitor?.configure()
        }
        val root = activeRoot()
        val pkg = root?.packageName?.toString()
        if (root == null || (pkg != INSTAGRAM && pkg != YOUTUBE) || !fresh(root)) {
            if (now < settleUntil) schedule(150)
            return
        }
        if (!Blockers.enabled(this, instagram = pkg == INSTAGRAM) ||
            AppLimits.isBlocked(this, pkg, System.currentTimeMillis())) return
        val guard = if (pkg == YOUTUBE) 750L else 400L
        val wait = (lastBack[pkg] ?: -guard) + guard - now
        if (wait > 0) { schedule(wait); return }
        if (playerVisible(root, pkg)) {
            // The system can change the active window during the node queries. Never navigate
            // back on a different app or on a detached player.
            val current = activeRoot()
            if (current?.packageName?.toString() == pkg && current.windowId == root.windowId && fresh(root)) {
                lastBack[pkg] = SystemClock.uptimeMillis()
                performGlobalAction(GLOBAL_ACTION_BACK)
                schedule(guard)
                return
            }
        }
        // A video can replace the feed without another content event. Keep a low-frequency
        // check only while the foreground is a protected app.
        schedule(if (now < settleUntil) 350 else 2000)
    }

    private fun fresh(node: AccessibilityNodeInfo) = try { node.refresh() } catch (_: IllegalStateException) { false }

    private fun playerVisible(root: AccessibilityNodeInfo, pkg: String): Boolean {
        fun visible(id: String, selected: Boolean = false): Boolean {
            val nodes = try { root.findAccessibilityNodeInfosByViewId("$pkg:id/$id") }
                catch (_: IllegalStateException) { return false }
            return nodes?.any { it != null && fresh(it) && it.isVisibleToUser &&
                it.packageName?.toString() == pkg && (!selected || it.isSelected) } == true
        }
        val youtube = pkg == YOUTUBE
        if ((if (youtube) YOUTUBE_IDS else INSTAGRAM_IDS).any { visible(it) }) return true
        // Compact layouts may expose individual player controls in place of a pager. A navigation
        // tab, thumbnail, feed shelf or a video title containing "Shorts" is not itself a player.
        val controls = if (youtube) {
            (visible("reel_like_button") || visible("reel_dislike_button")) &&
                (visible("reel_comment_button") || visible("reel_share_button") || visible("shorts_tab", true))
        } else {
            (visible("clips_tab", true) || visible("clips_viewer_video_container")) &&
                (visible("clips_viewer_like_button") || visible("clips_viewer_comments_button"))
        }
        if (controls) return true

        // Some releases render the player as virtual nodes with no resource IDs. Require the
        // selected destination AND its playing controls. Never match captions, search or feed text.
        fun control(label: String, selected: Boolean = false): Boolean {
            val candidates = try { root.findAccessibilityNodeInfosByText(label) }
                catch (_: IllegalStateException) { return false }
            return candidates?.any { node ->
                node != null && fresh(node) && node.packageName?.toString() == pkg &&
                    node.isVisibleToUser && (if (selected) node.isSelected else node.isClickable) &&
                    node.contentDescription?.toString()?.substringBefore(',')?.trim().equals(label, ignoreCase = true)
            } == true
        }
        return control(if (youtube) "Shorts" else "Reels", selected = true) &&
            (control("Like") || control("Unlike")) &&
            (if (youtube) control("Dislike") else control("Comment") || control("Comments"))
    }

    override fun onInterrupt() {
        monitor?.configure()
        scanTransition()
    }
    override fun onUnbind(intent: Intent?): Boolean { disconnect(); return super.onUnbind(intent) }
    override fun onDestroy() { disconnect(); super.onDestroy() }
    internal fun disconnect() {
        val active = monitor ?: return
        monitor = null
        handler.removeCallbacksAndMessages(null)
        unregisterReceiver(screen)
        active.close()
        AppLimits.detach(this)
    }

    companion object {
        const val INSTAGRAM = "com.instagram.android"
        const val YOUTUBE = "com.google.android.youtube"
        private val INSTAGRAM_IDS = listOf("clips_viewer_view_pager", "clips_viewer_pager", "clips_viewer_container",
            "root_clips_layout", "reel_viewer_fragment", "reel_pager", "clips_viewer_root", "clips_viewer_viewpager",
            "clips_viewer_fragment_container", "clips_viewer_recycler_view", "clips_viewer_pager_container")
        private val YOUTUBE_IDS = listOf("reel_watch_fragment_root", "reel_player_page_container", "reel_progress_bar",
            "shorts_container", "reel_watch_fragment", "reel_player_view", "reel_watch_player",
            "shorts_player_container", "reel_player_page", "reel_watch_fragment_container")
    }
}
