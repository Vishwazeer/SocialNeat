package app.socialneat

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private var serviceOn by mutableStateOf(false)
    private var refresh by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContent {
            SocialNeatTheme {
                LaunchedEffect(Unit) {
                    while (true) { delay(5000); refresh++ }
                }
                HomeScreen(
                    context = this,
                    serviceOn = serviceOn,
                    refresh = refresh,
                    onChanged = { refresh++ },
                    onOpenAccessibility = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                    onOpenAppInfo = {
                        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
                    },
                    onOpenInstagram = {
                        val open = packageManager.getLaunchIntentForPackage(INSTAGRAM)
                        if (open != null) startActivity(open)
                        else Toast.makeText(this, "Instagram isn't installed", Toast.LENGTH_SHORT).show()
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        serviceOn = isServiceEnabled(this)
        refresh++
        Updater.maybeCheck(this)
    }
}

fun isServiceEnabled(context: Context): Boolean {
    val me = ComponentName(context, FocusService::class.java)
    val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
    return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
}

@Composable
private fun Panel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Surface1)
            .border(1.dp, Hairline, RoundedCornerShape(24.dp))
            .padding(20.dp),
    ) { content() }
}

@Composable
private fun StatusPill(on: Boolean) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(Surface1)
            .border(1.dp, Hairline, RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(if (on) Lichen else Ember))
        Spacer(Modifier.width(8.dp))
        Text(if (on) "Active" else "Off", style = Type.small.copy(color = Ink, fontWeight = FontWeight.Medium))
    }
}

@Composable
private fun StepButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Surface2)
            .border(1.dp, Hairline, RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .graphicsLayer { alpha = if (enabled) 1f else 0.35f },
        contentAlignment = Alignment.Center,
    ) { Text(text, style = Type.title.copy(fontSize = 22.sp, color = Ink)) }
}

@Composable
private fun TodayPanel(usedMs: Long, limitMin: Int) {
    val fraction = if (limitMin == 0) 0f else (usedMs / (limitMin * 60_000f)).coerceIn(0f, 1f)
    val bar by animateFloatAsState(fraction, spring(dampingRatio = 0.9f, stiffness = 120f), label = "bar")
    val near = limitMin > 0 && fraction >= 0.85f
    Panel {
        Column {
            Text("TODAY ON INSTAGRAM", style = Type.label)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(formatDuration(usedMs), style = Type.mono.copy(fontSize = 44.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp))
                Text(
                    if (limitMin == 0) "  no daily limit" else "  of ${formatLimit(limitMin)}",
                    style = Type.body, modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            if (limitMin > 0) {
                Spacer(Modifier.height(14.dp))
                Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Surface2)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(bar).clip(RoundedCornerShape(3.dp)).background(if (near) Ember else Lichen))
                }
                Spacer(Modifier.height(8.dp))
                val left = (limitMin * 60_000L - usedMs).coerceAtLeast(0)
                Text(
                    if (left == 0L) "Limit reached. Instagram stays closed until tomorrow." else "${formatDuration(left)} left today",
                    style = Type.small.copy(color = if (near) Ember else InkMuted),
                )
            }
        }
    }
}

@Composable
private fun LimitPanel(context: Context, refresh: Int, onChanged: () -> Unit) {
    @Suppress("UNUSED_EXPRESSION") refresh
    val saved = DailyLimit.limitMin(context)
    // While dragging, show the value live; save when the finger lifts.
    var dragging by remember { mutableStateOf<Float?>(null) }
    val shown = dragging?.roundToInt() ?: saved
    fun commit(min: Int) {
        DailyLimit.setLimit(context, min.coerceIn(0, DailyLimit.MAX_MIN))
        dragging = null
        onChanged()
    }
    Panel {
        Column {
            Text("Daily limit", style = Type.title)
            Text("Once it's used up, Instagram won't open again until tomorrow.", style = Type.small)
            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                StepButton("−", enabled = shown > 0) { commit(shown - 1) }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        formatLimit(shown),
                        style = Type.mono.copy(fontSize = 26.sp, fontWeight = FontWeight.Bold, color = if (shown == 0) InkMuted else Ink),
                    )
                    if (shown > 0) Text("$shown min a day", style = Type.small.copy(color = InkSubtle))
                }
                StepButton("+", enabled = shown < DailyLimit.MAX_MIN) { commit(shown + 1) }
            }
            Spacer(Modifier.height(6.dp))
            Slider(
                value = (dragging ?: saved.toFloat()),
                onValueChange = { dragging = it },
                onValueChangeFinished = { dragging?.let { commit(it.roundToInt()) } },
                valueRange = 0f..DailyLimit.MAX_MIN.toFloat(),
                colors = SliderDefaults.colors(
                    thumbColor = Lichen, activeTrackColor = Lichen, inactiveTrackColor = Surface2,
                ),
            )
            Row(Modifier.fillMaxWidth()) {
                Text("No limit", style = Type.small.copy(color = InkSubtle, fontSize = 12.sp))
                Spacer(Modifier.weight(1f))
                Text(formatLimit(DailyLimit.MAX_MIN), style = Type.small.copy(color = InkSubtle, fontSize = 12.sp))
            }
        }
    }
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

@Composable
private fun SetupPanel(onOpenAccessibility: () -> Unit, onOpenAppInfo: () -> Unit) {
    Panel {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Turn on the blocker", style = Type.title)
            Text(
                "SocialNeat uses Android's accessibility permission to see which Instagram screen is open, cover the parts " +
                    "you switch off, and close Instagram when your time is up. To keep you on one reel, it also checks that " +
                    "reel's author and caption. None of this is saved or sent anywhere.",
                style = Type.body.copy(color = Ink),
            )
            listOf(
                "Open Accessibility settings, find SocialNeat focus blocker under Downloaded apps and switch it on.",
                "Greyed out? Open App info, tap the three dots at the top right, choose Allow restricted settings, then try again.",
                "On Xiaomi, set Battery saver to No restrictions and turn on Autostart in App info.",
            ).forEachIndexed { n, text ->
                Row {
                    Text("0${n + 1}", style = Type.mono.copy(color = Lichen, fontSize = 13.sp), modifier = Modifier.width(30.dp).padding(top = 2.dp))
                    Text(text, style = Type.body)
                }
            }
            PrimaryButton("Open Accessibility settings", onClick = onOpenAccessibility)
            SecondaryButton("Open App info", onOpenAppInfo)
        }
    }
}

@Composable
private fun HomeScreen(
    context: Context,
    serviceOn: Boolean,
    refresh: Int,
    onChanged: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onOpenInstagram: () -> Unit,
) {
    @Suppress("UNUSED_EXPRESSION") refresh
    val used = DailyLimit.usedMs(context)
    val limit = DailyLimit.limitMin(context)
    val wins = SessionStore.wins(context)

    Column(
        Modifier
            .fillMaxSize()
            .background(Canvas0)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp).reveal(0), verticalAlignment = Alignment.CenterVertically) {
            LogoMark(44.dp)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text("SocialNeat", style = Type.title.copy(fontSize = 22.sp))
                Text("Open Instagram on purpose", style = Type.small)
            }
            StatusPill(serviceOn)
        }

        if (!serviceOn) Box(Modifier.reveal(1)) { SetupPanel(onOpenAccessibility, onOpenAppInfo) }

        Box(Modifier.reveal(2)) { TodayPanel(used, limit) }
        Box(Modifier.reveal(3)) { LimitPanel(context, refresh, onChanged) }

        if (serviceOn) Box(Modifier.reveal(4).padding(top = 4.dp)) { PrimaryButton("Open Instagram", onClick = onOpenInstagram) }

        Spacer(Modifier.height(4.dp))
        Text("UPDATES", style = Type.label, modifier = Modifier.padding(start = 4.dp).reveal(5))
        Box(Modifier.reveal(5)) { UpdatesPanel(context, refresh, onChanged) }

        if (wins > 0) {
            Text(
                "You've walked away or closed on time $wins ${if (wins == 1) "time" else "times"}.",
                style = Type.small.copy(color = InkMuted),
                modifier = Modifier.padding(horizontal = 4.dp).reveal(5),
            )
        }

        Spacer(Modifier.height(12.dp))
        Text("HOW IT WORKS", style = Type.label, modifier = Modifier.padding(start = 4.dp).reveal(6))
        listOf(
            "Each time Instagram opens, choose why you're there, what to show and for how long.",
            "Anything you switch off is covered. Locked tabs ignore taps.",
            "When time runs out you can add one minute, once. Then it closes.",
            "Closing Instagram ends the session. The next open asks again.",
        ).forEachIndexed { n, text ->
            Row(Modifier.padding(horizontal = 4.dp).reveal(7 + n)) {
                Text("0${n + 1}", style = Type.mono.copy(color = InkSubtle, fontSize = 13.sp), modifier = Modifier.width(30.dp).padding(top = 3.dp))
                Text(text, style = Type.body)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
