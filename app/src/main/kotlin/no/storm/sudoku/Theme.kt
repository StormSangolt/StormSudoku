package no.storm.sudoku

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import no.storm.sudoku.engine.Level

data class Accent(val fill: Color, val ink: Color)

/**
 * Every level has its own weather, and a whole screen is painted in one tone of it. The order
 * follows the colours of a weather warning: still air, breeze, yellow, orange and full night storm.
 */
@Immutable
data class Palette(
    val ground: Color,
    val ink: Color,
    /** Marks what the player does: chosen cell, own digits, main button. */
    val accent: Accent,
    val error: Color,
) {
    val dark get() = ground.luminance() < 0.18f

    /** Raised surfaces such as the boxes of the board. */
    val cell get() = if (dark) lerp(ground, ink, 0.09f) else lerp(ground, Color.White, 0.42f)
    val line get() = lerp(ground, ink, 0.24f)
    val muted get() = lerp(ground, ink, 0.76f)
    val entry get() = accent.fill

    companion object {
        private fun of(ground: Long, ink: Long, accent: Long, onAccent: Long, error: Long) =
            Palette(Color(ground), Color(ink), Accent(Color(accent), Color(onAccent)), Color(error))

        private val light = listOf(
            of(0xFFC6DCD3, 0xFF0C2B26, 0xFF0B5F4F, 0xFFF0FBF6, 0xFFB3122F),
            of(0xFFA5C6DE, 0xFF08233A, 0xFF0A4775, 0xFFF0F8FF, 0xFFA8102C),
            of(0xFFE4B850, 0xFF291A02, 0xFF5E3300, 0xFFFFF4DA, 0xFFA3101C),
            of(0xFFE0693F, 0xFF240700, 0xFF430F00, 0xFFFFEBE2, 0xFF8A0020),
            of(0xFF1B2040, 0xFFE4E9FA, 0xFFF4C64F, 0xFF1B2040, 0xFFFF8A7A),
        )
        private val dark = listOf(
            of(0xFF0B201C, 0xFFD5EEE5, 0xFF82D9BE, 0xFF06201A, 0xFFFF8A7A),
            of(0xFF0A1B2A, 0xFFD5E7F6, 0xFF80BFEC, 0xFF06192A, 0xFFFF8A7A),
            of(0xFF221908, 0xFFF6E8C8, 0xFFEFBE50, 0xFF241800, 0xFFFF8A7A),
            of(0xFF29110A, 0xFFFBE2D9, 0xFFFF8B61, 0xFF2A0C02, 0xFFFFD9D2),
            of(0xFF0C0E20, 0xFFE1E6FA, 0xFFF4C64F, 0xFF14162B, 0xFFFF8A7A),
        )

        fun of(level: Level, night: Boolean) = (if (night) dark else light)[level.ordinal]

        /** A tone between two levels, for [position] 0..4. */
        fun at(position: Float, night: Boolean): Palette {
            val list = if (night) dark else light
            val p = position.coerceIn(0f, list.lastIndex.toFloat())
            val a = list[p.toInt()]
            val b = list[(p.toInt() + 1).coerceAtMost(list.lastIndex)]
            val t = p - p.toInt()
            return Palette(
                lerp(a.ground, b.ground, t), lerp(a.ink, b.ink, t),
                Accent(lerp(a.accent.fill, b.accent.fill, t), lerp(a.accent.ink, b.accent.ink, t)),
                lerp(a.error, b.error, t),
            )
        }
    }
}

val LocalPalette = compositionLocalOf { Palette.of(Level.EASY, false) }
val LocalNight = staticCompositionLocalOf { false }

/** Paints a screen in the tone of [level], sliding there when the level changes. */
@Composable
fun Toned(level: Level, content: @Composable BoxScope.() -> Unit) {
    val at by animateFloatAsState(level.ordinal.toFloat(), spring(1f, 260f), label = "tone")
    ToneAt(at, content)
}

@Composable
fun ToneAt(position: Float, content: @Composable BoxScope.() -> Unit) {
    val palette = Palette.at(position, LocalNight.current)
    CompositionLocalProvider(LocalPalette provides palette) {
        Box(Modifier.fillMaxSize().background(palette.ground)) { content() }
    }
}

private val Text = FontFamily(
    Font(R.font.archivo_text, FontWeight.Normal),
    Font(R.font.archivo_text_strong, FontWeight.Bold),
)
private val Wide = FontFamily(Font(R.font.archivo_wide, FontWeight.Bold))
private val Digit = FontFamily(
    Font(R.font.archivo_digit, FontWeight.Normal),
    Font(R.font.archivo_digit_strong, FontWeight.Bold),
)

object Type {
    private fun style(family: FontFamily, size: Int, line: Int, weight: FontWeight, spacing: Double = 0.0) = TextStyle(
        fontFamily = family, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = spacing.sp,
    )

    val huge = style(Wide, 128, 118, FontWeight.Bold, -6.0)
    val level = style(Wide, 46, 50, FontWeight.Bold, -1.8)
    val display = style(Wide, 27, 32, FontWeight.Bold, -0.7)
    val title = style(Wide, 18, 24, FontWeight.Bold, -0.2)
    val body = style(Text, 16, 23, FontWeight.Normal)
    val strong = style(Text, 16, 21, FontWeight.Bold)
    val small = style(Text, 13, 18, FontWeight.Normal, 0.1)
    val tiny = style(Text, 12, 15, FontWeight.Bold)
    val digit = style(Digit, 28, 30, FontWeight.Normal)

    /** Fixed-width digits, so a running clock does not wobble. */
    val clock = title.copy(fontFeatureSettings = "tnum")
}

val Soft = RoundedCornerShape(18.dp)

@Composable
fun Label(
    text: String,
    style: TextStyle = Type.body,
    modifier: Modifier = Modifier,
    color: Color = LocalPalette.current.ink,
    align: TextAlign = TextAlign.Start,
    maxLines: Int = Int.MAX_VALUE,
) = BasicText(
    text, modifier, style.copy(color = color, textAlign = align),
    maxLines = maxLines, overflow = TextOverflow.Ellipsis,
)

/** A tap that answers at once: the surface gives a little while the finger is down. */
fun Modifier.press(enabled: Boolean = true, label: String? = null, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (down) 0.96f else 1f, spring(0.55f, Spring.StiffnessHigh), label = "press")
    graphicsLayer {
        scaleX = scale
        scaleY = scale
        alpha = if (down) 0.8f else 1f
    }.clickable(source, null, enabled, label, Role.Button, onClick)
}
