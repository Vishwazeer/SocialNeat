package app.socialneat

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp

/*
 * Design system
 * Atmosphere: calm, quiet, deliberate. A dark zinc room with one soft light.
 * Neutrals are a single zinc ladder (never pure black); one muted accent, "Lichen", marks
 * what is on, chosen, or the one action to take. Hierarchy comes from weight and colour, not size.
 * Type: Outfit for everything you read, Geist Mono for time and numbers.
 */

// Zinc ladder
val Canvas0 = Color(0xFF0E0E10)   // screen background
val Surface1 = Color(0xFF17171A)  // cards, controls
val Surface2 = Color(0xFF1F1F23)  // raised / selected
val Hairline = Color(0xFF2A2A2F)  // 1px structure
val Ink = Color(0xFFF4F4F5)       // primary text
val InkMuted = Color(0xFFA1A1AA)  // secondary text
val InkSubtle = Color(0xFF71717A) // tertiary text, off states

// Single accent
val Lichen = Color(0xFF9CC4A9)    // on, selected, primary action
val LichenInk = Color(0xFF0F1712) // text on Lichen
val Ember = Color(0xFFE5826E)     // only for "time is nearly up" and limits

private fun outfit(weight: Int) = Font(
    R.font.outfit,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

val Outfit = FontFamily(outfit(400), outfit(500), outfit(600), outfit(700))
val GeistMono = FontFamily(
    Font(R.font.geist_mono_regular, FontWeight.Normal),
    Font(R.font.geist_mono_bold, FontWeight.Bold),
)

object Type {
    val display = TextStyle(fontFamily = Outfit, fontWeight = FontWeight.SemiBold, fontSize = 30.sp, lineHeight = 34.sp, letterSpacing = (-0.6).sp, color = Ink)
    val title = TextStyle(fontFamily = Outfit, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, lineHeight = 24.sp, letterSpacing = (-0.2).sp, color = Ink)
    val rowTitle = TextStyle(fontFamily = Outfit, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 20.sp, color = Ink)
    val body = TextStyle(fontFamily = Outfit, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp, color = InkMuted)
    val small = TextStyle(fontFamily = Outfit, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 17.sp, color = InkMuted)
    val label = TextStyle(fontFamily = Outfit, fontWeight = FontWeight.Medium, fontSize = 12.sp, letterSpacing = 1.1.sp, color = InkSubtle)
    val button = TextStyle(fontFamily = Outfit, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, letterSpacing = 0.1.sp)
    val mono = TextStyle(fontFamily = GeistMono, fontWeight = FontWeight.Normal, fontSize = 14.sp, color = Ink)
}

@Composable
fun SocialNeatTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Lichen, onPrimary = LichenInk,
            background = Canvas0, onBackground = Ink,
            surface = Surface1, onSurface = Ink,
            outline = Hairline,
        ),
        typography = Typography(
            bodyLarge = Type.body, bodyMedium = Type.body, labelLarge = Type.button,
            titleMedium = Type.rowTitle, headlineMedium = Type.display,
        ),
        content = content,
    )
}

/** The app mark, same drawing as the launcher icon: a story ring with a gap and a focus dot. */
@Composable
fun LogoMark(size: Dp, modifier: Modifier = Modifier) {
    Canvas(
        modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.3f))
            .background(Surface2),
    ) {
        val s = this.size.width / 72f
        val c = Offset(this.size.width / 2, this.size.height / 2)
        val r = 20f * s
        drawArc(
            Lichen, startAngle = -30f, sweepAngle = 300f, useCenter = false,
            topLeft = Offset(c.x - r, c.y - r), size = Size(2 * r, 2 * r),
            style = Stroke(width = 5.5f * s, cap = StrokeCap.Round),
        )
        drawCircle(Ink, radius = 6.5f * s, center = c)
        drawCircle(Lichen, radius = 3.2f * s, center = Offset(c.x + 12.5f * s, c.y - 18.3f * s))
    }
}
