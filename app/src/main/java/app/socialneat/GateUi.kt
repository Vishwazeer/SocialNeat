package app.socialneat

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

// ---- motion ---------------------------------------------------------------------------------

/** Rises and fades in after a short stagger, so lists cascade in instead of popping. */
fun Modifier.reveal(index: Int): Modifier = composed {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(40L * index)
        shown = true
    }
    val p by animateFloatAsState(
        if (shown) 1f else 0f,
        spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessLow),
        label = "reveal",
    )
    graphicsLayer {
        alpha = p
        translationY = (1f - p) * 14.dp.toPx()
    }
}

/** Slight press-in on touch, for tactile feedback. */
fun Modifier.pressable(source: MutableInteractionSource): Modifier = composed {
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.97f else 1f, spring(stiffness = Spring.StiffnessMedium), label = "press")
    graphicsLayer { scaleX = s; scaleY = s }
}

// ---- shared pieces ---------------------------------------------------------------------------

@Composable
fun PrimaryButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        enabled = enabled,
        interactionSource = source,
        modifier = Modifier.fillMaxWidth().height(56.dp).pressable(source),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Lichen, contentColor = LichenInk,
            disabledContainerColor = Surface1, disabledContentColor = InkSubtle,
        ),
    ) { Text(text, style = Type.button) }
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    OutlinedButton(
        onClick = onClick,
        interactionSource = source,
        modifier = Modifier.fillMaxWidth().height(52.dp).pressable(source),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Hairline),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Ink),
    ) { Text(text, style = Type.button.copy(fontWeight = FontWeight.Medium)) }
}

@Composable
private fun QuietButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = Type.small.copy(fontSize = 14.sp)) }
}

@Composable
private fun TodayChip(leftMs: Long) {
    val low = leftMs < 10 * 60_000L
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(Surface1)
            .border(1.dp, Hairline, RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(formatDuration(leftMs), style = Type.mono.copy(fontSize = 13.sp, color = if (low) Ember else Ink))
        Text(" left today", style = Type.small.copy(fontSize = 12.sp))
    }
}

// ---- purpose screen --------------------------------------------------------------------------

@Composable
private fun PurposeTile(p: Purpose, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) Surface2 else Surface1, label = "tileBg")
    val edge by animateColorAsState(if (selected) Lichen else Hairline, label = "tileEdge")
    val source = remember { MutableInteractionSource() }
    Row(
        modifier
            .pressable(source)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(1.dp, edge, RoundedCornerShape(14.dp))
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(p.icon), null, Modifier.size(18.dp), tint = if (selected) Lichen else InkMuted)
        Spacer(Modifier.width(10.dp))
        Text(p.title, style = Type.small.copy(fontSize = 14.sp, color = if (selected) Ink else InkMuted, fontWeight = FontWeight.Medium), maxLines = 1)
    }
}

@Composable
private fun SectionRow(s: Section, on: Boolean, modifier: Modifier, onToggle: () -> Unit) {
    val iconBg by animateColorAsState(if (on) Lichen.copy(alpha = 0.16f) else Surface2, label = "iconBg")
    val iconTint by animateColorAsState(if (on) Lichen else InkSubtle, label = "iconTint")
    val rowBg by animateColorAsState(if (on) Lichen.copy(alpha = 0.05f) else Color.Transparent, label = "rowBg")
    val haptic = LocalHapticFeedback.current
    val toggle = {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onToggle()
    }
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(rowBg)
            .clickable(onClick = toggle)
            .heightIn(min = 56.dp)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(iconBg),
            contentAlignment = Alignment.Center,
        ) { Icon(painterResource(s.icon), null, Modifier.size(21.dp), tint = iconTint) }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(s.label, style = Type.rowTitle.copy(color = if (on) Ink else InkMuted))
            Text(s.detail, style = Type.small.copy(color = InkSubtle))
        }
        Switch(
            checked = on,
            onCheckedChange = { toggle() },
            colors = SwitchDefaults.colors(
                checkedThumbColor = LichenInk, checkedTrackColor = Lichen, checkedBorderColor = Lichen,
                uncheckedThumbColor = InkSubtle, uncheckedTrackColor = Surface2, uncheckedBorderColor = Hairline,
            ),
        )
    }
}

@Composable
private fun MinuteSegments(selected: Int, maxMinutes: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Surface1)
            .border(1.dp, Hairline, RoundedCornerShape(16.dp))
            .padding(4.dp),
    ) {
        MINUTE_CHOICES.forEach { m ->
            val on = m == selected
            val allowed = m <= maxMinutes
            val bg by animateColorAsState(if (on) Surface2 else Color.Transparent, label = "seg")
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(bg)
                    .then(if (on) Modifier.border(1.dp, Lichen.copy(alpha = 0.6f), RoundedCornerShape(12.dp)) else Modifier)
                    .clickable(enabled = allowed) { onSelect(m) }
                    .heightIn(min = 52.dp)
                    .padding(vertical = 8.dp)
                    .graphicsLayer { alpha = if (allowed) 1f else 0.3f },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text("$m", style = Type.mono.copy(fontSize = 17.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, color = if (on) Lichen else Ink))
                Text("min", style = Type.small.copy(fontSize = 11.sp, color = InkSubtle))
            }
        }
    }
}

/** Shown when Instagram opens, unless there is time left from before. */
@Composable
fun GateScreen(
    wins: Int,
    leftTodayMs: Long,
    onStart: (purpose: Purpose, allowed: Set<Section>, minutes: Int) -> Unit,
    onNotNow: () -> Unit,
) {
    val maxMinutes = (leftTodayMs / 60_000L).toInt().coerceAtLeast(1)
    fun fit(m: Int) = m.coerceAtMost(maxMinutes)

    var purpose by remember { mutableStateOf<Purpose?>(null) }
    var allowed by remember { mutableStateOf(emptySet<Section>()) }
    var minutes by remember { mutableIntStateOf(fit(5)) }
    // Once you've set something yourself, picking a reason no longer changes it.
    var chosenByHand by remember { mutableStateOf(false) }
    var timeByHand by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(Canvas0)) {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = 52.dp, bottom = 16.dp),
        ) {
            Row(Modifier.fillMaxWidth().reveal(0), verticalAlignment = Alignment.CenterVertically) {
                LogoMark(26.dp)
                Spacer(Modifier.width(10.dp))
                Text("SocialNeat", style = Type.small.copy(color = InkMuted, fontWeight = FontWeight.Medium))
                Spacer(Modifier.weight(1f))
                TodayChip(leftTodayMs)
            }
            Spacer(Modifier.height(16.dp))
            // The main event: what Instagram will show.
            Column(
                Modifier
                    .fillMaxWidth()
                    .reveal(1)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Surface1)
                    .border(1.dp, Hairline, RoundedCornerShape(24.dp))
                    .padding(6.dp),
            ) {
                Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 6.dp), verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.weight(1f)) {
                        Text("Show while I'm in", style = Type.title)
                        Text("Anything off stays covered", style = Type.small)
                    }
                    Text("${allowed.size}/${Section.entries.size} on", style = Type.mono.copy(fontSize = 13.sp, color = if (allowed.isEmpty()) InkSubtle else Lichen))
                }
                Section.entries.forEachIndexed { i, s ->
                    val on = s in allowed
                    SectionRow(s, on, Modifier.reveal(2 + i)) {
                        chosenByHand = true
                        allowed = if (on) allowed - s else allowed + s
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            Text("What are you here for?", style = Type.title, modifier = Modifier.padding(start = 4.dp).reveal(5))

            Spacer(Modifier.height(12.dp))
            PURPOSES.chunked(2).forEachIndexed { i, row ->
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 8.dp).reveal(6 + i),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    row.forEach { p ->
                        PurposeTile(p, purpose == p, Modifier.weight(1f)) {
                            purpose = p
                            allowed = sectionsFor(p, allowed, chosenByHand)
                            if (!timeByHand) minutes = fit(p.minutes)
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Text("FOR HOW LONG", style = Type.label, modifier = Modifier.padding(start = 4.dp, bottom = 10.dp))
            MinuteSegments(minutes, maxMinutes) {
                timeByHand = true
                minutes = it
            }
            Text(
                "Profile, Saved and posting are always open.",
                style = Type.small.copy(color = InkSubtle),
                modifier = Modifier.padding(start = 6.dp, top = 10.dp),
            )
        }

        Column(
            Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Canvas0.copy(alpha = 0f), Canvas0), endY = 36f))
                .padding(horizontal = 20.dp)
                .padding(top = 6.dp, bottom = 32.dp),
        ) {
            PrimaryButton(
                purpose?.let { "Open for $minutes min" } ?: "Choose what you're here for",
                enabled = purpose != null,
            ) { purpose?.let { onStart(it, allowed, minutes) } }
            QuietButton(if (wins > 0) "Not now  ·  skipped $wins times so far" else "Not now", onNotNow)
        }
    }
}

// ---- end screens -----------------------------------------------------------------------------

@Composable
private fun EndScreen(
    icon: Int,
    tint: Color,
    progress: Float,
    content: @Composable ColumnScope.() -> Unit,
    actions: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(Canvas0)
            .padding(horizontal = 24.dp)
            .padding(top = 96.dp, bottom = 32.dp),
    ) {
        Box(Modifier.size(84.dp).reveal(0), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(84.dp)) {
                val w = 3.dp.toPx()
                val inset = w / 2
                drawArc(Hairline, 0f, 360f, false, Offset(inset, inset), Size(size.width - w, size.height - w), style = Stroke(w))
                drawArc(tint, -90f, 360f * progress, false, Offset(inset, inset), Size(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round))
            }
            Icon(painterResource(icon), null, Modifier.size(30.dp), tint = tint)
        }
        Spacer(Modifier.height(32.dp))
        Column(Modifier.reveal(1)) { content() }
        Spacer(Modifier.weight(1f))
        Column(Modifier.reveal(2), verticalArrangement = Arrangement.spacedBy(10.dp)) { actions() }
    }
}

/** Shown when the session's time runs out while Instagram is open. */
@Composable
fun TimeUpScreen(session: Session, canExtend: Boolean, onLeave: () -> Unit, onExtend: () -> Unit) {
    val spent = ((System.currentTimeMillis() - session.startedAt) / 60_000L).coerceAtLeast(1)
    EndScreen(
        icon = R.drawable.ic_hourglass, tint = Lichen, progress = 1f,
        content = {
            Text("Time's up", style = Type.display)
            Spacer(Modifier.height(10.dp))
            Text("You spent $spent min. You came for: ${session.purpose.title.lowercase()}.", style = Type.body.copy(color = Ink))
            Text(if (canExtend) "Done, or need one more minute?" else "That was your extra minute.", style = Type.body)
        },
        actions = {
            PrimaryButton("Close Instagram", onClick = onLeave)
            if (canExtend) SecondaryButton("One more minute", onExtend)
        },
    )
}

/** Shown when today's Instagram time is used up. There is no way past it until tomorrow. */
@Composable
fun LimitScreen(usedMs: Long, limitMin: Int, onLeave: () -> Unit) {
    EndScreen(
        icon = R.drawable.ic_hourglass, tint = Ember, progress = 1f,
        content = {
            Text("That's Instagram\nfor today", style = Type.display)
            Spacer(Modifier.height(10.dp))
            Text("You've used ${formatDuration(usedMs)} of your ${formatLimit(limitMin)} daily limit.", style = Type.body.copy(color = Ink))
            Text("It opens again tomorrow.", style = Type.body)
        },
        actions = { PrimaryButton("Close Instagram", onClick = onLeave) },
    )
}
