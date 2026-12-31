package no.storm.sudoku

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import no.storm.sudoku.engine.Level

data class Accent(val fill: Color, val ink: Color)

class Palette(
    val dark: Boolean,
    val ground: Color,
    val cell: Color,
    val line: Color,
    val ink: Color,
    val muted: Color,
    val entry: Color,
    val error: Color,
) {
    fun accent(level: Level): Accent = when (level) {
        Level.EASY -> Accent(Color(0xFFFFD23F), INK)
        Level.MEDIUM -> Accent(Color(0xFFFF8FB3), INK)
        Level.HARD -> Accent(Color(0xFFFF5A36), INK)
        Level.EXPERT -> Accent(Color(0xFF2F5BFF), Color.White)
        Level.EXTREME -> Accent(if (dark) Color(0xFF17735A) else Color(0xFF0B4D3A), Color.White)
    }

    companion object {
        private val INK = Color(0xFF12181B)
        val Light = Palette(
            false, Color(0xFFF3F5F6), Color.White, Color(0xFFC3CBCF), INK,
            Color(0xFF566168), Color(0xFF1B45D6), Color(0xFFC81E1E),
        )
        val Dark = Palette(
            true, Color(0xFF0F1315), Color(0xFF1C2226), Color(0xFF3D474C), Color(0xFFF0F3F4),
            Color(0xFF9CA8AE), Color(0xFF9DB7FF), Color(0xFFFF7A6B),
        )
    }
}

val LocalPalette = staticCompositionLocalOf { Palette.Light }

val Grotesk = FontFamily(
    Font(R.font.schibsted_regular, FontWeight.Normal),
    Font(R.font.schibsted_medium, FontWeight.Medium),
    Font(R.font.schibsted_bold, FontWeight.Bold),
    Font(R.font.schibsted_black, FontWeight.Black),
)

object Type {
    private fun style(size: Int, line: Int, weight: FontWeight, spacing: Double = 0.0) = TextStyle(
        fontFamily = Grotesk, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight,
        letterSpacing = spacing.sp,
    )

    val huge = style(120, 112, FontWeight.Black, -4.0)
    val display = style(32, 36, FontWeight.Black, -0.6)
    val title = style(21, 26, FontWeight.Bold, -0.2)
    val body = style(16, 23, FontWeight.Normal)
    val strong = style(16, 22, FontWeight.Bold)
    /** Fixed-width digits, so a running clock does not wobble. */
    val clock = title.copy(fontFeatureSettings = "tnum")
    val small = style(13, 18, FontWeight.Medium)
}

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
