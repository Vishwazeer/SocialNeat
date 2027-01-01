package app.socialneat

import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo

const val INSTAGRAM = "com.instagram.android"

enum class Tab { HOME, REELS, MESSAGES, SEARCH, PROFILE }

/**
 * What is on Instagram's screen right now, read from its view ids
 * (for example `reels_tray_container` is the stories row, `clips_tab` the Reels tab).
 * Each id is looked up directly, which is far faster than walking the whole screen.
 * Instagram renames ids now and then; when that happens, update the names here.
 */
class IgScreen private constructor() {
    var screen = Rect()
    var tabBar: Rect? = null
    var selectedTab: Tab? = null
    var storiesTray: Rect? = null
    var feedActionBar: Rect? = null
    var searchBar: Rect? = null
    var searchActive = false
    var storyViewerOpen = false
    var dmThreadOpen = false
    val tabs = mutableMapOf<Tab, Rect>()

    /** The scrolling Home list, so we can scroll back up to the stories row. */
    var feedList: AccessibilityNodeInfo? = null
    var homeTabNode: AccessibilityNodeInfo? = null

    /** A full-screen reel viewer (from a DM, Explore, a profile or Saved). */
    var reelPager: AccessibilityNodeInfo? = null
    /** Identifies the reel on screen (author + caption), to notice a swipe to another reel. */
    var reelKey: String? = null
    var reelButtons: Rect? = null
    var reelTopBar: Rect? = null

    /** A guess at what [tab] will look like, from this screen's layout: used to cover a tab the instant it's tapped. */
    fun asTab(tab: Tab, sameTabEarlier: IgScreen?): IgScreen = IgScreen().also { p ->
        p.screen = Rect(screen)
        p.tabBar = tabBar
        p.selectedTab = tab
        p.tabs.putAll(tabs)
        p.feedActionBar = sameTabEarlier?.feedActionBar
        p.storiesTray = sameTabEarlier?.storiesTray
        p.searchBar = sameTabEarlier?.searchBar
    }

    companion object {
        val TAB_IDS = mapOf(
            "feed_tab" to Tab.HOME,
            "clips_tab" to Tab.REELS,
            "direct_tab" to Tab.MESSAGES,
            "search_tab" to Tab.SEARCH,
            "profile_tab" to Tab.PROFILE,
        )

        /** A typical layout for a screen this size, used to build panels ahead of time. */
        fun template(width: Int, height: Int) = IgScreen().apply {
            screen = Rect(0, 0, width, height)
            tabBar = Rect(0, height * 11 / 12, width, height)
            feedActionBar = Rect(0, height / 24, width, height / 10)
            storiesTray = Rect(0, height / 10, width, height / 4)
            searchBar = Rect(0, height / 24, width, height / 10)
        }

        /** The feed video's sound button while its sound is on, or null. Instagram labels it for screen readers. */
        fun soundOffButton(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            var node = root.findAccessibilityNodeInfosByText("Turn sound off").firstOrNull()
            while (node != null && !node.isClickable) node = node.parent
            return node
        }

        private fun AccessibilityNodeInfo.bounds() = Rect().also { getBoundsInScreen(it) }

        private fun AccessibilityNodeInfo.find(id: String): List<AccessibilityNodeInfo> =
            findAccessibilityNodeInfosByViewId(if (':' in id) id else "$INSTAGRAM:id/$id").filter { it.isVisibleToUser }

        private fun AccessibilityNodeInfo.first(id: String) = find(id).firstOrNull()

        private fun AccessibilityNodeInfo.selfOrChildSelected(): Boolean {
            if (isSelected) return true
            for (i in 0 until childCount) {
                val c = getChild(i) ?: continue
                if (c.isSelected || c.selfOrChildSelected()) return true
            }
            return false
        }

        fun read(root: AccessibilityNodeInfo): IgScreen {
            val s = IgScreen()
            root.getBoundsInScreen(s.screen)

            s.storyViewerOpen = root.first("reel_viewer_root") != null
            if (s.storyViewerOpen) return s // full-screen story: nothing else matters

            s.tabBar = root.first("tab_bar")?.bounds()?.takeIf { it.height() > 0 }
            if (s.tabBar != null) {
                for ((id, tab) in TAB_IDS) {
                    val node = root.first(id) ?: continue
                    s.tabs[tab] = node.bounds()
                    if (tab == Tab.HOME) s.homeTabNode = node
                    if (s.selectedTab == null && node.selfOrChildSelected()) s.selectedTab = tab
                }
            }

            when (s.selectedTab) {
                Tab.HOME -> {
                    s.storiesTray = root.first("reels_tray_container")?.bounds()?.takeIf { it.height() > 0 }
                    s.feedActionBar = root.first("main_feed_action_bar")?.bounds()
                    s.feedList = root.find("android:id/list").firstOrNull { it.isScrollable }
                }
                Tab.SEARCH -> s.readSearchBar(root)
                else -> Unit
            }

            root.first("clips_viewer_view_pager")?.let { pager ->
                s.reelPager = pager
                val author = root.first("clips_author_username")?.let { it.text ?: it.contentDescription }
                val caption = root.first("clips_caption_component")?.let { it.text ?: it.contentDescription }
                s.reelKey = listOfNotNull(author, caption?.take(60)).joinToString("|").takeIf { it.isNotBlank() }
                s.reelButtons = root.first("clips_ufi_component")?.bounds()
                s.reelTopBar = root.first("clips_viewer_action_bar")?.bounds()
            }

            if (s.tabBar == null) {
                s.dmThreadOpen = root.first("row_thread_composer_edittext") != null ||
                    root.first("direct_thread_fragment_container") != null
            }
            return s
        }
    }

    private fun readSearchBar(root: AccessibilityNodeInfo) {
        val bar = root.first("action_bar_search_edit_text") ?: findEditable(root) ?: return
        searchBar = bar.bounds()
        val typed = !bar.text.isNullOrBlank() && !(Build.VERSION.SDK_INT >= 26 && bar.isShowingHintText)
        searchActive = bar.isFocused || typed
    }

    /** Fallback when the search box id changes: the first editable field near the top. */
    private fun findEditable(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>().apply { add(root) }
        var seen = 0
        while (queue.isNotEmpty() && seen++ < 400) {
            val n = queue.removeFirst()
            if (n.isEditable && n.isVisibleToUser) return n
            for (i in 0 until n.childCount) n.getChild(i)?.let(queue::add)
        }
        return null
    }
}
