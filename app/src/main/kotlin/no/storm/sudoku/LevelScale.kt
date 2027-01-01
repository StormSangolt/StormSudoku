package no.storm.sudoku

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.absoluteValue
import kotlin.math.cos
import no.storm.sudoku.engine.Level

/**
 * Five wind barbs from still air to storm, with a marker that follows [position]. Tap one, or hold
 * and slide: [onSlide] gets the place under the finger as 0..4, and null when it lets go.
 */
@Composable
fun LevelScale(
    position: Float, modifier: Modifier = Modifier, onSlide: (Float?) -> Unit, onPick: (Level) -> Unit,
) {
    val palette = LocalPalette.current
    val slide by rememberUpdatedState(onSlide)
    var touched by remember { mutableStateOf(false) }
    var under by remember { mutableFloatStateOf(0f) }
    val lift by animateFloatAsState(if (touched) 1f else 0f, spring(0.5f, 700f), label = "lift")
    Row(
        modifier.fillMaxWidth().background(palette.cell, Soft).drawBehind {
            val w = size.width / Level.entries.size
            // Held, the marker swells and rises with the barb inside it.
            val m = (4 - 4 * lift).dp.toPx()
            val rise = (16 * lift).dp.toPx()
            drawRoundRect(
                palette.accent.fill, Offset(position * w + m, m - rise), Size(w - 2 * m, size.height - 2 * m + rise),
                CornerRadius((14 + 4 * lift).dp.toPx()),
            )
        }.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val last = Level.entries.lastIndex.toFloat()
                fun at(x: Float) = (x / size.width * Level.entries.size - 0.5f).coerceIn(0f, last)
                under = at(down.position.x)
                touched = true
                try {
                    val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                    if (start != null) {
                        under = at(start.position.x)
                        slide(under)
                        horizontalDrag(start.id) {
                            it.consume()
                            under = at(it.position.x)
                            slide(under)
                        }
                    }
                } finally {
                    touched = false
                    slide(null)
                }
            }
        },
    ) {
        for (level in Level.entries) {
            val on = (position - level.ordinal).absoluteValue < 0.5f
            val name = stringResource(level.title)
            Box(
                Modifier.weight(1f).press { onPick(level) }.heightIn(min = 54.dp).semantics {
                    contentDescription = name
                    selected = on
                },
                Alignment.Center,
            ) {
                WindBarb(
                    level, if (on) palette.accent.ink else palette.ink,
                    Modifier.graphicsLayer {
                        val near = lift * swell(under - level.ordinal)
                        scaleX = 1f + 0.5f * near
                        scaleY = scaleX
                        translationY = -9.dp.toPx() * near
                    },
                )
            }
        }
    }
}

/** How much a barb grows, [away] steps from the finger: fully under it, and fading out past its neighbours. */
internal fun swell(away: Float): Float {
    val x = away.absoluteValue / 1.8f
    return if (x >= 1f) 0f else (1f + cos(x * PI.toFloat())) / 2f
}
