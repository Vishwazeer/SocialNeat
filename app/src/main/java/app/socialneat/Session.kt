package app.socialneat

import android.content.Context
import androidx.annotation.DrawableRes
import java.time.LocalDate

/** The parts of Instagram that can be switched off. Profile, Saved and posting are always available. */
enum class Section(@param:DrawableRes val icon: Int, val label: String, val detail: String) {
    STORIES(R.drawable.ic_stories, "Stories", "Stories row and the story viewer"),
    FEED(R.drawable.ic_feed, "Home feed", "Posts and suggested reels on Home"),
    REELS(R.drawable.ic_reels, "Reels", "The endless Reels tab"),
    MESSAGES(R.drawable.ic_chat, "Messages", "Your inbox and chats"),
    SEARCH(R.drawable.ic_search, "Search", "Find people and accounts by name"),
    EXPLORE(R.drawable.ic_explore, "Explore grid", "Suggested posts under Search"),
}

/** A reason for opening Instagram, with the sections it needs and a sensible time. */
data class Purpose(@param:DrawableRes val icon: Int, val title: String, val allowed: Set<Section>, val minutes: Int)

val PURPOSES = listOf(
    Purpose(R.drawable.ic_bookmark, "Saved posts", emptySet(), 5),
    Purpose(R.drawable.ic_chat, "Reply to DMs", setOf(Section.MESSAGES), 5),
    Purpose(R.drawable.ic_stories, "Watch stories", setOf(Section.STORIES), 5),
    Purpose(R.drawable.ic_post, "Post something", emptySet(), 10),
    Purpose(R.drawable.ic_search, "Look someone up", setOf(Section.SEARCH), 2),
    Purpose(R.drawable.ic_browse, "Just browsing", emptySet(), 10), // everything starts off: switch on only what you came for
)

val MINUTE_CHOICES = listOf(2, 5, 10, 15, 30)

/** When time is up you can add this much, once. */
const val EXTENSION_MINUTES = 1

data class Session(
    val purpose: Purpose,
    val allowed: Set<Section>,
    val startedAt: Long,
    val endsAt: Long,
    val extended: Boolean = false,
) {
    fun remainingMs(now: Long = System.currentTimeMillis()) = (endsAt - now).coerceAtLeast(0)
    fun isOver(now: Long = System.currentTimeMillis()) = now >= endsAt
    fun progress(now: Long = System.currentTimeMillis()) =
        ((now - startedAt).toFloat() / (endsAt - startedAt)).coerceIn(0f, 1f)
}

/** The running session lives in memory in the accessibility service's process; preferences hold small stats. */
object SessionStore {
    @Volatile
    var current: Session? = null

    private fun prefs(c: Context) = c.getSharedPreferences("socialneat", Context.MODE_PRIVATE)

    /** Times you tapped "Not now" or closed on time. */
    fun wins(c: Context) = prefs(c).getInt("wins", 0)

    fun addWin(c: Context) = prefs(c).edit().putInt("wins", wins(c) + 1).apply()
}

/** Today's Instagram time and the daily limit. Changes to the limit apply at once. */
object DailyLimit {
    /** Highest limit the slider offers, in minutes; 0 means no limit. */
    const val MAX_MIN = 360

    private fun prefs(c: Context) = c.getSharedPreferences("socialneat", Context.MODE_PRIVATE)
    private fun today() = LocalDate.now().toEpochDay()

    /** The daily limit in minutes; 0 means none. */
    fun limitMin(c: Context): Int = prefs(c).getInt("limit_min", 0)

    fun setLimit(c: Context, newMin: Int) {
        // Also clears any change an older version had scheduled for tomorrow.
        prefs(c).edit().putInt("limit_min", newMin).remove("pending_from").remove("pending_min").apply()
    }

    fun usedMs(c: Context): Long {
        val p = prefs(c)
        return if (p.getLong("used_day", -1) == today()) p.getLong("used_ms", 0) else 0
    }

    fun addUsage(c: Context, ms: Long) {
        prefs(c).edit().putLong("used_day", today()).putLong("used_ms", usedMs(c) + ms).apply()
    }

    /** Milliseconds left today, or null when there is no limit. */
    fun leftMs(c: Context): Long? {
        val limit = limitMin(c)
        if (limit == 0) return null
        return (limit * 60_000L - usedMs(c)).coerceAtLeast(0)
    }

    fun reached(c: Context) = leftMs(c) == 0L
}

fun formatRemaining(ms: Long): String {
    val total = (ms + 999) / 1000
    return "%d:%02d".format(total / 60, total % 60)
}

/** "1h 20m", "45m", "0m". */
fun formatDuration(ms: Long): String {
    val m = ms / 60_000
    return when {
        m >= 60 && m % 60 == 0L -> "${m / 60}h"
        m >= 60 -> "${m / 60}h ${m % 60}m"
        else -> "${m}m"
    }
}

fun formatLimit(min: Int) = if (min == 0) "No limit" else formatDuration(min * 60_000L)
