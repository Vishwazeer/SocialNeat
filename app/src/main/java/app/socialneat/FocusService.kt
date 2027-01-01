package app.socialneat

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.core.content.ContextCompat

/**
 * Watches for Instagram. When it opens, asks for a purpose, time limit and which sections to show.
 * While the session runs it covers the switched-off sections and shows the time left.
 * Closing Instagram (home, another app, screen off) pauses the session and the next open carries on with it;
 * time running out shows the time's-up screen, and only then is the purpose asked again.
 */
class FocusService : AccessibilityService(), GateListener {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var overlays: Overlays
    private lateinit var gate: GateOverlay

    private var igInFront = false
    private var scanQueued = false
    private var lastBackAt = 0L
    private var homePackage: String? = null

    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = endSession("screen off")
    }

    /** Sent the moment the Home or Recents button is pressed. */
    private val homeButton = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.getStringExtra("reason") in setOf("homekey", "recentapps")) uncoverForExit()
        }
    }

    override fun onServiceConnected() {
        overlays = Overlays(this, ::uncoverForExit)
        gate = GateOverlay(this, this)
        running = this
        homePackage = packageManager.resolveActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY,
        )?.activityInfo?.packageName
        ContextCompat.registerReceiver(this, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
        @Suppress("DEPRECATION") // only sending it is restricted
        ContextCompat.registerReceiver(this, homeButton, IntentFilter(Intent.ACTION_CLOSE_SYSTEM_DIALOGS), ContextCompat.RECEIVER_NOT_EXPORTED)
        handler.postDelayed(updateCheck, 20_000)
        if (Consent.given(this)) queueScan(300) // Instagram may already be open
    }

    /** Looks for a new SocialNeat release now and then; never installs while Instagram is open. */
    private val updateCheck = object : Runnable {
        override fun run() {
            Updater.maybeCheck(this@FocusService) { igInFront || gate.isShowing }
            handler.postDelayed(this, 60 * 60 * 1000L)
        }
    }

    override fun onDestroy() {
        running = null
        handler.removeCallbacksAndMessages(null)
        if (SessionStore.current != null) SessionStore.pause(this)
        runCatching { unregisterReceiver(screenOff) }
        runCatching { unregisterReceiver(homeButton) }
        if (::overlays.isInitialized) overlays.clearAll()
        if (::gate.isInitialized) gate.hide()
        super.onDestroy()
    }

    override fun onInterrupt() {}

    /** Android only sends events from Instagram here (see accessibility_config.xml); other apps are never listened to. */
    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.packageName?.toString() != INSTAGRAM || !Consent.given(this)) return
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> onInstagramInFront()
            // Drawing starts before Android reports the new window. Act on that, unless it's the tail end of closing.
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED ->
                if (!igInFront && !gate.isShowing && System.currentTimeMillis() - leftAt > CLOSING_MS) onInstagramInFront()
            AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                val tab = tabTapped(event)
                if (tab != null) coverAhead(tab) else if (isStoryTap(event)) uncoverForStory()
            }
        }
        // Screen checks are cheap (direct id lookups), so react on the next frame.
        queueScan(if (event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) 16L else 0L)
    }

    // ---- noticing that Instagram was left ---------------------------------------------------

    private var goneSince = 0L
    private var lastKeyboardTop: Int? = null

    /** Other apps send us nothing, so while Instagram is open, look at which windows are on screen a few times a second. */
    private val watchWindows = object : Runnable {
        override fun run() {
            if (!igInFront) return
            try {
                checkWindows()
            } catch (e: RuntimeException) {
                Log.w(TAG, "window check failed", e)
            }
            if (igInFront) handler.postDelayed(this, WATCH_MS)
        }
    }

    private fun startWatching() {
        goneSince = 0
        handler.removeCallbacks(watchWindows)
        handler.postDelayed(watchWindows, WATCH_MS)
    }

    private fun checkWindows() {
        val now = System.currentTimeMillis()
        if (now - maxOf(if (gate.isShowing) gate.shownAt else 0, resumedAt) < OPENING_MS) return // Instagram may still be opening
        val apps = appsOnScreen()
        if (INSTAGRAM !in apps && apps.any { it !in TRANSIENT_PACKAGES }) {
            // Uncover at once, but only end the session after a moment: windows can be missing briefly while they change.
            if (!gate.isShowing) {
                overlays.clearBlocks()
                overlays.hidePill()
            }
            if (goneSince == 0L) goneSince = now
            if (now - goneSince >= GONE_MS) endSession("another app is in front")
            return
        }
        goneSince = 0
        if (gate.isShowing || SessionStore.current == null || now < uncoveredUntil) return
        if (homePackage in apps) return hideWhileLeaving()
        val keyboard = keyboardTop()
        if (keyboard != lastKeyboardTop) {
            lastKeyboardTop = keyboard
            queueScan(0)
        }
    }

    /** Names of the apps with a window on screen. Nothing else about them is looked at. */
    private fun appsOnScreen(): Set<String> = windows
        .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
        .mapNotNullTo(mutableSetOf()) { it.root?.packageName?.toString() }

    /** Until then covers stay down, because Instagram looks like it's being left. */
    private var uncoveredUntil = 0L

    /** Instagram is starting to close: covers go now. If it turns out to stay, they are back in a moment. */
    private fun uncoverForExit() {
        if (gate.isShowing) return endSession("home button on a SocialNeat screen")
        if (!igInFront || SessionStore.current == null) return
        uncoveredUntil = System.currentTimeMillis() + EXIT_GRACE_MS
        overlays.clearBlocks()
        overlays.hidePill()
        handler.postDelayed({ queueScan(0) }, EXIT_GRACE_MS)
    }

    /** The home screen is visible behind a shrinking Instagram: the covers must not outlive it. */
    private fun homeShowing(): Boolean = homePackage != null && homePackage in appsOnScreen()

    /** Take everything down now; if the gesture is cancelled, the next check puts it back. */
    private fun hideWhileLeaving() {
        overlays.clearBlocks()
        overlays.hidePill()
        if (!instagramOnScreen()) endSession("home screen in front") else queueScan(60)
    }

    // ---- instant cover on tab taps ---------------------------------------------------------

    private var lastScreen: IgScreen? = null

    /** Kept between sessions: this phone's real layout, for building the next session's covers at the right size. */
    private var knownLayout: IgScreen? = null
    private val lastByTab = mutableMapOf<Tab, IgScreen>()

    private fun tabTapped(event: AccessibilityEvent): Tab? {
        val id = event.source?.viewIdResourceName?.substringAfter(":id/")
        IgScreen.TAB_IDS[id]?.let { return it }
        val desc = event.contentDescription?.toString() ?: return null
        return when {
            desc.startsWith("Home") -> Tab.HOME
            desc.startsWith("Reels") -> Tab.REELS
            desc.startsWith("Message") -> Tab.MESSAGES
            desc.startsWith("Search") -> Tab.SEARCH
            desc.startsWith("Profile") -> Tab.PROFILE
            else -> null
        }
    }

    private fun isStoryTap(event: AccessibilityEvent): Boolean {
        val desc = event.source?.contentDescription ?: event.contentDescription ?: return false
        return desc.contains("story", ignoreCase = true)
    }

    /** A story avatar was tapped and stories are allowed: drop the Home covers now so they never sit over the story. */
    private fun uncoverForStory() {
        val session = SessionStore.current ?: return
        if (Section.STORIES !in session.allowed) return
        overlays.show(emptyList())
        overlays.showSkirt(emptyList())
    }

    /** A tab was just tapped: put its covers up now, before Instagram even draws it. The next scan fine-tunes them. */
    private fun coverAhead(tab: Tab) {
        val session = SessionStore.current ?: return
        val last = lastScreen ?: return
        if (gate.isShowing) return
        val predicted = last.asTab(tab, lastByTab[tab])
        apply(predicted, blocksFor(predicted, session))
    }

    /** Show the panels, plus a skirt around the floating tab bar when a panel reaches down to it. */
    private fun apply(ig: IgScreen, blocks: List<Block>) {
        overlays.show(blocks)
        val tabBar = ig.tabBar
        val reachesBar = tabBar != null && blocks.any { it.rect.bottom >= tabBar.top - 2 }
        overlays.showSkirt(if (reachesBar) skirtRects(ig) else emptyList())
    }

    /**
     * Instagram's tab bar floats over the feed, which shows (and scrolls) around and below it.
     * Cover everything from the tab bar's top to the screen's bottom except the tab buttons.
     */
    private fun skirtRects(ig: IgScreen): List<Rect> {
        val bar = ig.tabBar ?: return emptyList()
        val w = ig.screen.width()
        val bottom = ig.screen.bottom
        val tabs = ig.tabs.values.filter { !it.isEmpty }
        if (tabs.isEmpty()) return emptyList()
        val u = Rect(tabs.first()).apply { tabs.forEach { union(it) } }
        return listOf(
            Rect(0, bar.top, w, u.top),
            Rect(0, u.top, u.left, u.bottom),
            Rect(u.right, u.top, w, u.bottom),
            Rect(0, u.bottom, w, bottom),
        ).filter { it.width() > 0 && it.height() > 0 }
    }

    // ---- one reel at a time ---------------------------------------------------------------

    private var reelAnchor: String? = null
    private var lastReelBackAt = 0L

    private fun reelBlock(screen: Rect) =
        Block(Rect(screen), R.drawable.ic_reels, "One reel at a time", "Taking you back to the reel you opened", null)

    /**
     * A reel opened from a DM, Explore, a profile or Saved, with Reels switched off:
     * guard the video against swipes, and if one slips through anyway, scroll back to the first reel.
     * Returns the area to guard, or null.
     */
    private fun singleReel(ig: IgScreen, allowed: Set<Section>, now: Long, blocks: MutableList<Block>): Rect? {
        val pager = ig.reelPager
        val inReelsTab = ig.tabBar != null && ig.selectedTab == Tab.REELS
        if (pager == null || inReelsTab || Section.REELS in allowed) {
            reelAnchor = null
            return null
        }
        val key = ig.reelKey
        if (reelAnchor == null) {
            reelAnchor = key
        } else if (key != null && key != reelAnchor) {
            blocks += reelBlock(ig.screen)
            if (now - lastReelBackAt > 300) {
                lastReelBackAt = now
                Log.d(TAG, "reel swiped away from '$reelAnchor' to '$key', going back")
                pager.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
            }
            queueScan(150)
        }
        val sc = ig.screen
        return Rect(
            sc.left,
            ig.reelTopBar?.bottom ?: (sc.top + sc.height() / 10),
            ig.reelButtons?.left ?: (sc.right - dp(64)),
            sc.bottom - dp(72),
        )
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    /** A tap on the guarded reel: pass it on to Instagram as play/pause. */
    private fun toggleReelPlayback() {
        val root = instagramRoot() ?: return
        listOf("clips_expanded_touch_view", "clips_video_container", "clips_viewer_video_layout").firstNotNullOfOrNull { id ->
            root.findAccessibilityNodeInfosByViewId("$INSTAGRAM:id/$id").firstOrNull { it.isVisibleToUser && it.isClickable }
        }?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    private var lastScrollUpAt = 0L

    /** Feed off, stories on, but the stories row scrolled away: scroll Home back to the top. */
    private fun keepStoriesInView(ig: IgScreen, allowed: Set<Section>, now: Long) {
        val lost = ig.selectedTab == Tab.HOME && ig.tabBar != null && ig.storiesTray == null &&
            Section.FEED !in allowed && Section.STORIES in allowed
        if (!lost || now - lastScrollUpAt < 250) return
        lastScrollUpAt = now
        val list = ig.feedList
        if (list == null || !list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) {
            // Tapping Home while on Home makes Instagram jump to the top.
            ig.homeTabNode?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
        queueScan(150)
    }

    // ---- app switching -------------------------------------------------------------------

    /** Set when you choose to leave, so the closing Instagram doesn't bring the purpose screen back up. */
    private var leavingUntil = 0L

    private fun onInstagramInFront() {
        val settling = leavingUntil - System.currentTimeMillis()
        if (settling > 0) return queueScan(settling + 50) // still here after that? then ask again
        if (!igInFront) {
            igInFront = true
            startWatching()
        }
        val s = SessionStore.current
        when {
            DailyLimit.reached(this) -> {
                SessionStore.current = null
                showGate(GateMode.Limit)
            }
            s == null -> if (!gate.isShowing && !resumeSession()) showGate(GateMode.Ask)
            s.isOver() -> if (!gate.isShowing) showGate(GateMode.TimeUp(s))
        }
    }

    private var resumedAt = 0L
    private var leftAt = 0L

    /** Instagram has only just come back, and the home screen may still be fading out behind it. */
    private fun opening() = System.currentTimeMillis() - resumedAt < OPENING_MS

    /** What Instagram showed when it was last closed: the best guess at what it opens with. */
    private var screenWhenLeft: IgScreen? = null

    /** Instagram is back with time left: same sections, same timer, no questions. Returns false when there's nothing to resume. */
    private fun resumeSession(): Boolean {
        val session = SessionStore.resume(this) ?: return false
        resumedAt = System.currentTimeMillis()
        // Cover first and check after, so blocked parts don't flash by while Instagram opens.
        (screenWhenLeft ?: knownLayout?.let { it.asTab(Tab.HOME, it) })?.let {
            apply(it, blocksFor(it, session))
            overlays.showTabLocks(tabLocks(it, session.allowed))
        }
        startTicker()
        return true
    }

    /** Instagram was closed: take everything down and keep any time left for the next open. */
    private fun endSession(reason: String) {
        if (!igInFront && !gate.isShowing && SessionStore.current == null) return
        Log.d(TAG, "session ended: $reason")
        igInFront = false
        leftAt = System.currentTimeMillis()
        if (SessionStore.current != null) SessionStore.pause(this)
        uncoveredUntil = 0
        screenWhenLeft = lastScreen ?: screenWhenLeft
        lastScreen = null
        lastByTab.clear()
        reelAnchor = null
        overlays.clearAll()
        gate.hide()
    }

    private fun showGate(mode: GateMode) {
        overlays.clearAll()
        gate.show(mode)
        // While you're choosing, get the covers every session needs ready behind the screen.
        handler.removeCallbacks(prewarmTabBar)
        if (mode == GateMode.Ask) handler.postDelayed(prewarmTabBar, 700)
    }

    private val prewarmTabBar = object : Runnable {
        override fun run() {
            val t = knownLayout ?: return
            if (!gate.isShowing) return
            if (overlays.prewarmTabBar(skirtRects(t), tabLocks(t.asTab(Tab.HOME, t), emptySet()))) handler.postDelayed(this, 100)
        }
    }

    private fun goHome() {
        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    // ---- gate callbacks ------------------------------------------------------------------

    override fun onStart(purpose: Purpose, allowed: Set<Section>, minutes: Int) {
        val now = System.currentTimeMillis()
        val wanted = minutes * 60_000L
        val length = minOf(wanted, DailyLimit.leftMs(this))
        val session = Session(purpose, allowed, startedAt = now, endsAt = now + length)
        SessionStore.current = session
        // The purpose screen stays up until the covers are in place, so blocked parts never flash by.
        gate.linger()
        val m = resources.displayMetrics
        val t = knownLayout ?: IgScreen.template(m.widthPixels, m.heightPixels)
        overlays.prewarm(listOf(Tab.HOME, Tab.SEARCH).flatMap { blocksFor(t.asTab(it, t), session) })
        startTicker()
        revealWhenCovered(now + REVEAL_TIMEOUT_MS)
    }

    /** Drop the lingering purpose screen once Instagram's screen was read and covered, or after a short timeout. */
    private fun revealWhenCovered(deadline: Long) {
        if (gate.isShowing) return // time or the daily limit ran out meanwhile
        val covered = instagramRoot() != null && lastCoveredAt >= deadline - REVEAL_TIMEOUT_MS
        if (covered || System.currentTimeMillis() >= deadline) {
            handler.postDelayed({ if (!gate.isShowing) gate.hide() }, 48) // let the covers reach the screen first
        } else {
            queueScan(0)
            handler.postDelayed({ revealWhenCovered(deadline) }, 16)
        }
    }

    private var lastCoveredAt = 0L

    override fun onNotNow() {
        SessionStore.addWin(this)
        leavingUntil = System.currentTimeMillis() + LEAVE_SETTLE_MS
        gate.hide()
        goHome()
    }

    override fun onLeave() {
        // Being turned away by the daily limit isn't a win; closing when a session's time is up is.
        if (SessionStore.current != null) SessionStore.addWin(this)
        leavingUntil = System.currentTimeMillis() + LEAVE_SETTLE_MS
        endSession("closed from an end screen")
        goHome()
    }

    override fun onExtend() {
        val extra = minOf(EXTENSION_MINUTES * 60_000L, DailyLimit.leftMs(this))
        SessionStore.current = SessionStore.current?.copy(
            endsAt = System.currentTimeMillis() + extra,
            extended = true,
        )
        gate.hide()
        queueScan(0)
    }

    // ---- timer ---------------------------------------------------------------------------

    /** Runs once a second, but only while there is a session, so it costs nothing the rest of the day. */
    private val ticker = object : Runnable {
        override fun run() {
            tick()
            if (SessionStore.current != null) handler.postDelayed(this, 1000)
        }
    }

    private fun startTicker() {
        handler.removeCallbacks(ticker)
        lastTickAt = System.currentTimeMillis()
        ticker.run()
    }

    private var lastTickAt = 0L

    private fun tick() {
        val now = System.currentTimeMillis()
        val sinceLast = (now - lastTickAt).coerceIn(0, 2000)
        lastTickAt = now
        val s = SessionStore.current
        if (s == null || !igInFront || gate.isShowing) return overlays.hidePill()
        // Count time spent in Instagram toward today's limit.
        DailyLimit.addUsage(this, sinceLast)
        if (DailyLimit.reached(this)) {
            SessionStore.current = null
            return showGate(GateMode.Limit)
        }
        if (s.isOver(now)) return showGate(GateMode.TimeUp(s))
        if (now < uncoveredUntil) return
        queueScan(0) // catches anything the events missed
        val left = s.remainingMs(now)
        overlays.showPill(s.purpose.icon, formatRemaining(left), s.progress(now), urgent = left < 30_000)
    }

    // ---- blocking ------------------------------------------------------------------------

    private val scanRunnable = Runnable {
        scanQueued = false
        // Android can switch an accessibility service off after a crash. One odd screen must not cost the blocker.
        try {
            scan()
        } catch (e: RuntimeException) {
            Log.w(TAG, "screen check failed", e)
        }
    }

    private fun queueScan(delayMs: Long) {
        if (scanQueued) return
        scanQueued = true
        handler.postDelayed(scanRunnable, delayMs)
    }

    private fun instagramOnScreen(): Boolean = rootInActiveWindow?.packageName == INSTAGRAM || INSTAGRAM in appsOnScreen()

    private fun instagramRoot(): AccessibilityNodeInfo? {
        rootInActiveWindow?.takeIf { it.packageName == INSTAGRAM }?.let { return it }
        // Only app windows: asking each of our own covers for its content would be slow and pointless.
        return windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isActive }
            ?.root?.takeIf { it.packageName == INSTAGRAM }
    }

    private fun scan() {
        if (gate.isShowing) return overlays.clearBlocks()
        if (System.currentTimeMillis() < uncoveredUntil) return
        if (igInFront && SessionStore.current != null && !opening() && homeShowing()) return hideWhileLeaving()
        val root = instagramRoot() ?: return
        // Instagram is on screen: without a running session it must ask first, however it got here
        // (including when this service starts, or restarts after an update, with Instagram already open).
        val before = SessionStore.current
        if (!igInFront || before == null || before.isOver() || DailyLimit.reached(this)) onInstagramInFront()
        val session = SessionStore.current // it may have just resumed
        if (session == null || gate.isShowing) return overlays.clearBlocks()
        val ig = IgScreen.read(root)
        // Positions read while the window grows or shrinks are wrong: keep the covers as they are until it settles.
        val fullWidth = ig.screen.width() >= resources.displayMetrics.widthPixels
        if (opening() && !fullWidth) return queueScan(32)
        val allowed = session.allowed
        val now = System.currentTimeMillis()

        // Full-screen viewers: step back out of them.
        val escape = (ig.storyViewerOpen && Section.STORIES !in allowed) ||
            (ig.dmThreadOpen && Section.MESSAGES !in allowed)
        if (escape) {
            Log.d(TAG, "escape story=${ig.storyViewerOpen} dm=${ig.dmThreadOpen}")
            overlays.clearBlocks()
            if (now - lastBackAt > 700) {
                lastBackAt = now
                performGlobalAction(GLOBAL_ACTION_BACK)
            }
            return
        }

        if (ig.tabBar != null && fullWidth) {
            lastScreen = ig
            if (ig.storiesTray != null) knownLayout = ig
            ig.selectedTab?.let { lastByTab[it] = ig }
        }
        val keyboardTop = keyboardTop()
        val blocks = blocksFor(ig, session).toMutableList()
        val guard = singleReel(ig, allowed, now, blocks)?.above(keyboardTop)
        logState(ig, blocks)
        apply(ig, blocks.mapNotNull { b -> b.rect.above(keyboardTop)?.let { b.copy(rect = it) } })
        overlays.showReelGuard(guard, ::toggleReelPlayback)
        overlays.showTabLocks(tabLocks(ig, allowed).mapNotNull { it.above(keyboardTop) })
        lastCoveredAt = now
        if (ig.selectedTab == Tab.HOME && Section.FEED !in allowed) muteFeed(root, now)
        keepStoriesInView(ig, allowed, now)
    }

    private var lastMuteAt = 0L

    /** Feed videos keep playing under the cover: switch their sound off with Instagram's own button. */
    private fun muteFeed(root: AccessibilityNodeInfo, now: Long) {
        if (now - lastMuteAt < 500) return // give the button time to change
        val button = IgScreen.soundOffButton(root) ?: return
        lastMuteAt = now
        Log.d(TAG, "muting the covered feed")
        button.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    /** Top edge of the on-screen keyboard, or null when it's closed. */
    private fun keyboardTop(): Int? = windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        ?.let { w -> Rect().also(w::getBoundsInScreen) }
        ?.takeIf { it.height() > 0 }?.top

    /** The part of this area above the keyboard, so covers never sit on the keys; null if nothing is left. */
    private fun Rect.above(keyboardTop: Int?): Rect? {
        if (keyboardTop == null || bottom <= keyboardTop) return this
        return Rect(left, top, right, keyboardTop).takeIf { it.height() > 0 }
    }

    private var lastLog = ""

    /** One line per change of screen, for `adb logcat -s SocialNeat` when checking a new Instagram version. */
    private fun logState(ig: IgScreen, blocks: List<Block>) {
        val line = "tab=${ig.selectedTab} tabBar=${ig.tabBar} tray=${ig.storiesTray} " +
            "search=${ig.searchBar}/${ig.searchActive} blocks=${blocks.map { "${it.title} ${it.rect}" }}"
        if (line != lastLog) {
            lastLog = line
            Log.d(TAG, line)
            if (ig.reelPager != null) Log.d(TAG, "  reel=${ig.reelKey} buttons=${ig.reelButtons} top=${ig.reelTopBar}")
        }
    }

    /** Reels, Messages and Search tabs that are switched off get a lock that eats the tap, so they never open. */
    private fun tabLocks(ig: IgScreen, allowed: Set<Section>): List<Rect> {
        if (ig.tabBar == null) return emptyList()
        return listOfNotNull(
            ig.tabs[Tab.REELS]?.takeIf { Section.REELS !in allowed && ig.selectedTab != Tab.REELS },
            ig.tabs[Tab.MESSAGES]?.takeIf { Section.MESSAGES !in allowed && ig.selectedTab != Tab.MESSAGES },
            ig.tabs[Tab.SEARCH]?.takeIf {
                Section.SEARCH !in allowed && Section.EXPLORE !in allowed && ig.selectedTab != Tab.SEARCH
            },
        )
    }

    private fun blocksFor(ig: IgScreen, session: Session): List<Block> {
        val tabBar = ig.tabBar ?: return emptyList() // tab bar hidden: a post, profile or saved item is open
        val allowed = session.allowed
        val w = ig.screen.width()
        val screenTop = ig.screen.top
        val hint = "You came for: ${session.purpose.title.lowercase()}"
        val savedHint = "Your saved posts: Profile → ☰ → Saved"
        val blocks = mutableListOf<Block>()

        when (ig.selectedTab) {
            Tab.HOME -> {
                val feedOff = Section.FEED !in allowed
                val storiesOff = Section.STORIES !in allowed
                val actionBarBottom = ig.feedActionBar?.bottom ?: screenTop
                val tray = ig.storiesTray?.let { Rect(it).apply { top = maxOf(top, actionBarBottom) } }
                    ?.takeIf { it.height() > 0 }
                when {
                    // Nothing on Home is wanted: cover the whole page, top bar included.
                    feedOff && storiesOff -> blocks += Block(
                        Rect(0, screenTop, w, tabBar.top), R.drawable.ic_feed, "Home is off", hint, savedHint,
                    )
                    // Stories wanted, feed not: keep the stories row, cover everything under it.
                    feedOff -> blocks += Block(
                        Rect(0, tray?.bottom ?: actionBarBottom, w, tabBar.top), R.drawable.ic_feed, "Feed is off", hint, savedHint,
                    )
                    storiesOff && tray != null -> blocks += Block(tray, R.drawable.ic_stories, "Stories hidden", null, null)
                }
            }
            Tab.REELS -> if (Section.REELS !in allowed) {
                blocks += Block(Rect(0, screenTop, w, tabBar.top), R.drawable.ic_reels, "Reels are off", hint, savedHint)
            }
            Tab.MESSAGES -> if (Section.MESSAGES !in allowed) {
                blocks += Block(Rect(0, screenTop, w, tabBar.top), R.drawable.ic_chat, "Messages are off", hint, null)
            }
            Tab.SEARCH -> when {
                Section.EXPLORE in allowed -> Unit
                Section.SEARCH !in allowed ->
                    blocks += Block(Rect(0, screenTop, w, tabBar.top), R.drawable.ic_search, "Search is off", hint, null)
                !ig.searchActive -> {
                    val top = ig.searchBar?.let { it.bottom + 8 } ?: (screenTop + tabBar.height())
                    blocks += Block(Rect(0, top, w, tabBar.top), R.drawable.ic_explore, "Explore is off", "Tap the search bar to find someone", null)
                }
            }
            Tab.PROFILE, null -> Unit
        }
        return blocks
    }

    companion object {
        private const val TAG = "SocialNeat"
        private const val LEAVE_SETTLE_MS = 700L
        private const val EXIT_GRACE_MS = 600L
        private const val OPENING_MS = 500L
        private const val CLOSING_MS = 1500L
        private const val REVEAL_TIMEOUT_MS = 400L
        private const val WATCH_MS = 150L
        private const val GONE_MS = 300L

        /** The service while it is switched on, so a pause can switch it off. */
        var running: FocusService? = null
            private set

        /** Windows that pop up over Instagram without closing it: system UI, share sheet, photo picker, permission prompts. */
        private val TRANSIENT_PACKAGES = setOf(
            "android",
            "com.android.systemui",
            "miui.systemui.plugin",
            "com.android.intentresolver",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",
            "com.lbe.security.miui",
            "com.android.providers.media.module",
            "com.google.android.providers.media.module",
            "com.google.android.photopicker",
        )
    }
}
