package app.socialneat

import android.content.Context
import androidx.compose.runtime.Composable

/** Google Play updates this copy, so it never looks for updates itself and has no network access. */
object Updater {
    @Suppress("UNUSED_PARAMETER")
    fun maybeCheck(c: Context, busy: () -> Boolean = { false }) = Unit
}

@Suppress("UNUSED_PARAMETER")
@Composable
fun UpdatesSection(context: Context, refresh: Int, onChanged: () -> Unit) = Unit
