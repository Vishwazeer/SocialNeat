package app.socialneat

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun UpdatesSection(context: Context, refresh: Int, onChanged: () -> Unit) {
    Text("UPDATES", style = Type.label, modifier = Modifier.padding(start = 4.dp).reveal(5))
    Box(Modifier.reveal(5)) { UpdatesPanel(context, refresh, onChanged) }
}

@Composable
private fun UpdatesPanel(context: Context, refresh: Int, onChanged: () -> Unit) {
    @Suppress("UNUSED_EXPRESSION") refresh
    val auto = Updater.autoUpdate(context)
    val canInstall = Updater.canInstall(context)
    var status by remember { mutableStateOf(Updater.status(context)) }
    LaunchedEffect(refresh) { status = Updater.status(context) }
    Panel {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Install updates automatically", style = Type.rowTitle)
                    Text("New versions from GitHub, whenever you're online", style = Type.small)
                }
                Switch(
                    checked = auto,
                    onCheckedChange = { Updater.setAutoUpdate(context, it); onChanged() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = LichenInk, checkedTrackColor = Lichen, checkedBorderColor = Lichen,
                        uncheckedThumbColor = InkSubtle, uncheckedTrackColor = Surface2, uncheckedBorderColor = Hairline,
                    ),
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("v${Updater.currentVersion(context)}", style = Type.mono.copy(fontSize = 13.sp, color = InkMuted))
                Text("  ·  $status", style = Type.small.copy(color = InkSubtle), modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(14.dp))
            if (!canInstall) {
                Text("Android needs your OK once before SocialNeat can install its own updates.", style = Type.small.copy(color = Lichen))
                Spacer(Modifier.height(10.dp))
                SecondaryButton("Allow installing updates") {
                    context.startActivity(
                        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
            SecondaryButton("Check and update now") {
                status = "Checking…"
                Updater.check(context, install = true) { onChanged() }
            }
        }
    }
}
