package app.socialneat

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Google Play requires a clear explanation of the accessibility use, and a tap to agree, before it starts.
 * Until then the Play copy's service does nothing, even if it was switched on in Settings.
 */
object Consent {
    private fun prefs(c: Context) = c.getSharedPreferences("socialneat", Context.MODE_PRIVATE)

    fun given(c: Context): Boolean = BuildConfig.FLAVOR != "play" || prefs(c).getBoolean("accessibility_consent", false)
    fun give(c: Context) = prefs(c).edit().putBoolean("accessibility_consent", true).apply()
}

@Composable
fun DisclosureScreen(onAgree: () -> Unit, onDecline: () -> Unit) {
    BackHandler(onBack = onDecline)
    Column(Modifier.fillMaxSize().background(Canvas0).safeDrawingPadding().padding(horizontal = 20.dp, vertical = 16.dp)) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            LogoMark(44.dp)
            Text("How SocialNeat uses accessibility", style = Type.display)
            Text(
                "SocialNeat uses Android's AccessibilityService API to block the parts of Instagram you choose and to keep your time limit.",
                style = Type.body.copy(color = Ink),
            )
            listOf(
                "What it reads" to "Instagram's screen while Instagram is open: which tab, story, chat or reel is showing, and the author and " +
                    "caption of a reel you opened, to keep you on that one reel. It also checks the names of apps on screen to notice when you leave Instagram.",
                "What it does" to "Asks why you opened Instagram, covers sections you switched off, mutes or goes back from them, and closes Instagram when your time is up.",
                "What happens to it" to "What it reads stays in your phone's memory for that moment. It is never saved, sent or shared.",
            ).forEachIndexed { n, (title, text) ->
                Row {
                    Text("0${n + 1}", style = Type.mono.copy(color = Lichen, fontSize = 13.sp), modifier = Modifier.width(30.dp).padding(top = 2.dp))
                    Column {
                        Text(title, style = Type.rowTitle)
                        Spacer(Modifier.height(4.dp))
                        Text(text, style = Type.body)
                    }
                }
            }
            Text("You can switch this off at any time in Android's Accessibility settings.", style = Type.small)
        }
        Spacer(Modifier.height(16.dp))
        PrimaryButton("Agree and continue", onClick = onAgree)
        Spacer(Modifier.height(8.dp))
        SecondaryButton("Not now", onDecline)
    }
}
