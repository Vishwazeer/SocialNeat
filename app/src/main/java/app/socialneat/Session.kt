package app.socialneat

import android.content.Context
import androidx.annotation.DrawableRes
import java.time.LocalDate

/** The parts of Instagram that can be switched off. Profile, Saved and posting are always available. */
enum class Section(@param:DrawableRes val icon: Int, val label: String, val detail: String) {
    STORIES(R.drawable.ic_stories, "Stories", "Stories row and the story viewer"),
    FEED(R.drawable.ic_feed, "Home feed", "Posts and reels on Home"),
    REELS(R.drawable.ic_reels, "Reels", "The endless Reels tab"),
    MESSAGES(R.drawable.ic_chat, "Messages", "Your inbox and chats"),
    SEARCH(R.drawable.ic_search, "Search", "Find people by name"),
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

/** What a reason switches on. Sections you have already switched yourself are left exactly as they are. */
fun sectionsFor(purpose: Purpose, current: Set<Section>, chosenByHand: Boolean): Set<Section> =
    if (chosenByHand) current else purpose.allowed

val MINUTE_CHOICES = listOf(2, 5, 10, 15, 30)

/** When time is up you can add this much, once. */
const val EXTENSION_MINUTES = 1

/** Come back to Instagram within this time and the session carries on; later, it asks again. */
const val RETURN_WINDOW_MS = 30_000L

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

    /** What to keep when Instagram is closed early, or null when there's no time worth keeping. */
    fun paused(now: Long = System.currentTimeMillis()): PausedSession? =
        PausedSession(purpose, allowed, spentMs = now - startedAt, leftMs = remainingMs(now), extended, pausedAt = now).takeIf { it.leftMs >= 1000 }
}

/** A session waiting a moment for Instagram to be opened again. Time away doesn't count. */
data class PausedSession(
    val purpose: Purpose, val allowed: Set<Section>, val spentMs: Long, val leftMs: Long, val extended: Boolean, val pausedAt: Long,
) {
    fun canResume(now: Long) = now - pausedAt in 0..RETURN_WINDOW_MS

    fun resume(now: Long, leftTodayMs: Long) =
        Session(purpose, allowed, startedAt = now - spentMs, endsAt = now + minOf(leftMs, leftTodayMs), extended)

    fun encode() = listOf(purpose.title, allowed.joinToString(",") { it.name }, spentMs, leftMs, extended, pausedAt).joinToString("|")

    companion object {
        /** Null when the text isn't a session this version knows. */
        fun decode(text: String): PausedSession? = runCatching {
            val p = text.split('|')
            PausedSession(
                PURPOSES.first { it.title == p[0] },
                p[1].split(',').filter { it.isNotEmpty() }.map(Section::valueOf).toSet(),
                spentMs = p[2].toLong(), leftMs = p[3].toLong(), extended = p[4].toBooleanStrict(), pausedAt = p[5].toLong(),
            )
        }.getOrNull()
    }
}

/** The running session lives in memory in the accessibility service's process; preferences hold a paused one and small stats. */
object SessionStore {
    @Volatile
    var current: Session? = null

    private fun prefs(c: Context) = c.getSharedPreferences("socialneat", Context.MODE_PRIVATE)

    /** Instagram was closed: keep what's left of the session for a quick return. */
    fun pause(c: Context) {
        val paused = current?.paused()
        current = null
        prefs(c).edit().apply { if (paused != null) putString("paused_session", paused.encode()) else remove("paused_session") }.apply()
    }

    /** Carry on with a session paused moments ago. An older one is dropped. */
    fun resume(c: Context): Session? {
        val paused = prefs(c).getString("paused_session", null)?.let(PausedSession::decode) ?: return null
        prefs(c).edit().remove("paused_session").apply()
        val now = System.currentTimeMillis()
        if (!paused.canResume(now)) return null
        return paused.resume(now, DailyLimit.leftMs(c)).also { current = it }
    }

    /** Times you tapped "Not now" or closed on time. */
    fun wins(c: Context) = prefs(c).getInt("wins", 0)

    fun addWin(c: Context) = prefs(c).edit().putInt("wins", wins(c) + 1).apply()
}

/** Today's Instagram time and the daily limit. Changes to the limit apply at once. */
object DailyLimit {
    /** The slider's range in minutes. There is always a limit. */
    const val MIN_MIN = 1
    const val MAX_MIN = 180

    private fun prefs(c: Context) = c.getSharedPreferences("socialneat", Context.MODE_PRIVATE)
    private fun today() = LocalDate.now().toEpochDay()

    /** The daily limit in minutes. */
    fun limitMin(c: Context): Int = inRange(prefs(c).getInt("limit_min", MAX_MIN))

    /** Older versions allowed up to 6 hours, or 0 for no limit: both now mean the highest limit. */
    fun inRange(min: Int): Int = if (min < MIN_MIN) MAX_MIN else min.coerceAtMost(MAX_MIN)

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

    /** Milliseconds left today. */
    fun leftMs(c: Context): Long = (limitMin(c) * 60_000L - usedMs(c)).coerceAtLeast(0)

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

fun formatLimit(min: Int) = formatDuration(min * 60_000L)
