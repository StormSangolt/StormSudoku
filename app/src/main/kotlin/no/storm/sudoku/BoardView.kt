package no.storm.sudoku

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import no.storm.sudoku.engine.Elimination
import no.storm.sudoku.engine.Grid
import no.storm.sudoku.engine.Step
import kotlin.math.abs
import kotlin.math.max

/** Everything the board can show at once. The same view serves play, lessons and replay. */
class BoardLook(
    val values: List<Int>,
    val givens: List<Int>,
    val wrong: Set<Int> = emptySet(),
    val notes: List<Int> = emptyList(),
    val selected: Int? = null,
    val sameDigit: Int = 0,
    /** Cells of the pattern being explained. */
    val pattern: Set<Int> = emptySet(),
    val secondPattern: Set<Int> = emptySet(),
    /** Rows, columns or boxes to tint. */
    val region: Set<Int> = emptySet(),
    val patternDigits: Set<Int> = emptySet(),
    val strikes: Set<Elimination> = emptySet(),
    val flagged: Set<Int> = emptySet(),
    /** 0..1 per cell, or -1 for no value. */
    val heat: FloatArray? = null,
    val hidden: Boolean = false,
)

fun Step.regionCells(): Set<Int> = units.flatMap { Grid.units[it].toList() }.toSet()

fun BoardLook.explaining(step: Step, candidates: List<Int>) = BoardLook(
    values, givens, wrong,
    notes = if (step.isPlacement) notes else candidates,
    pattern = step.cells.toSet(),
    secondPattern = step.otherCells.toSet(),
    region = step.regionCells(),
    patternDigits = step.digits.toSet(),
    strikes = step.eliminations.toSet(),
)

class Waves {
    class Wave(val origin: Int, val cells: Set<Int>, val color: Color, val progress: Animatable<Float, *>)

    val active = mutableStateListOf<Wave>()

    suspend fun run(origin: Int, cells: Set<Int>, color: Color, millis: Int) {
        val wave = Wave(origin, cells, color, Animatable(0f))
        active += wave
        try {
            wave.progress.animateTo(1f, tween(millis, easing = LinearEasing))
        } finally {
            active -= wave
        }
    }

    fun tint(cell: Int): Pair<Color, Float>? {
        var best: Pair<Color, Float>? = null
        for (w in active) {
            if (cell !in w.cells) continue
            val d = max(abs(cell / 9 - w.origin / 9), abs(cell % 9 - w.origin % 9)).toFloat()
            val x = w.progress.value * 12f - d
            val strength = if (x < 0f || x > 4f) 0f else if (x < 1f) x else (4f - x) / 3f
            if (strength > (best?.second ?: 0f)) best = w.color to strength
        }
        return best
    }
}

/**
 * @param onSlide called when a digit was picked by holding a cell and sliding to it. Null turns it off.
 */
@Composable
fun BoardView(
    look: BoardLook,
    accent: Accent,
    modifier: Modifier = Modifier,
    waves: Waves? = null,
    onTap: ((Int) -> Unit)? = null,
    canSlide: (Int) -> Boolean = { true },
    onSlide: ((Int, Int) -> Unit)? = null,
    onLens: () -> Unit = {},
) {
    val palette = LocalPalette.current
    val measurer = rememberTextMeasurer(64)
    val density = LocalDensity.current
    var lens by remember { mutableStateOf<Lens?>(null) }
    val tap by rememberUpdatedState(onTap)
    val slide by rememberUpdatedState(onSlide)
    val slidable by rememberUpdatedState(canSlide)
    val lensMoved by rememberUpdatedState(onLens)

    BoxWithConstraints(modifier.aspectRatio(1f).zIndex(if (lens != null) 5f else 0f)) {
        val side = constraints.maxWidth.toFloat()
        val geo = remember(side) { Geometry(side, with(density) { 1.dp.toPx() }) }
        val digitSize = with(density) { (geo.cell * 0.62f).toSp() }
        val noteSize = with(density) { (geo.cell * 0.25f).toSp() }
        val lensSize = with(density) { 26.dp.toSp() }
        fun set(style: androidx.compose.ui.text.TextStyle) =
            (1..9).map { measurer.measure(it.toString(), style) }

        val black = remember(side) { set(Type.body.copy(fontSize = digitSize, lineHeight = digitSize, fontWeight = FontWeight.Black)) }
        val medium = remember(side) { set(Type.body.copy(fontSize = digitSize, lineHeight = digitSize, fontWeight = FontWeight.Medium)) }
        val small = remember(side) { set(Type.body.copy(fontSize = noteSize, lineHeight = noteSize, fontWeight = FontWeight.Medium)) }
        val smallBold = remember(side) { set(Type.body.copy(fontSize = noteSize, lineHeight = noteSize, fontWeight = FontWeight.Black)) }
        val lensDigits = remember(side) { set(Type.title.copy(fontSize = lensSize, lineHeight = lensSize)) }

        val touch = if (onTap == null) Modifier else Modifier.pointerInput(geo) {
            val key = 58.dp.toPx()
            awaitEachGesture {
                val down = awaitFirstDown()
                val cell = geo.cellAt(down.position) ?: return@awaitEachGesture
                down.consume()
                tap?.invoke(cell)
                val held = withTimeoutOrNull(240L) {
                    while (true) {
                        val change = awaitPointerEvent().changes.first()
                        if (!change.pressed) break
                        if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop * 1.5f) break
                    }
                } == null
                if (!held || slide == null || !slidable(cell)) return@awaitEachGesture
                val below = geo.top(cell) < key * 1.2f
                val left = (geo.left(cell) + geo.cell / 2 - key * 1.5f).coerceIn(0f, side - key * 3)
                val top = if (below) geo.top(cell) + geo.cell + key * 0.3f else geo.top(cell) - key * 3.3f
                var current = Lens(cell, Offset(left, top), key, 0)
                lens = current
                lensMoved()
                try {
                    while (true) {
                        val change = awaitPointerEvent().changes.first()
                        change.consume()
                        val digit = current.digitAt(change.position)
                        if (digit != current.digit) {
                            current = current.copy(digit = digit)
                            lens = current
                            if (digit != 0) lensMoved()
                        }
                        if (!change.pressed) {
                            if (digit != 0) slide?.invoke(cell, digit)
                            break
                        }
                    }
                } finally {
                    lens = null
                }
            }
        }

        Canvas(Modifier.fillMaxSize().then(touch)) {
            for (b in 0..8) {
                val c = b / 3 * 27 + b % 3 * 3
                drawRect(palette.line, Offset(geo.left(c), geo.top(c)), Size(geo.block, geo.block))
            }
            for (c in 0..80) drawCell(c, look, accent, palette, geo, waves, black, medium, small, smallBold)
        }
        if (onTap != null) CellSemantics(look, geo, onTap)
        lens?.let { l -> Canvas(Modifier.fillMaxSize()) { drawLens(l, accent, palette, lensDigits) } }
    }
}

private class Geometry(side: Float, val hair: Float) {
    val gap = hair * 4
    val cell = (side - gap * 2 - hair * 6) / 9
    val block = cell * 3 + hair * 2
    private fun at(i: Int) = i * cell + (i - i / 3) * hair + i / 3 * gap
    fun left(c: Int) = at(c % 9)
    fun top(c: Int) = at(c / 9)
    fun cellAt(p: Offset): Int? {
        val n = (0..8).lastOrNull { at(it) <= p.x } ?: return null
        val r = (0..8).lastOrNull { at(it) <= p.y } ?: return null
        return r * 9 + n
    }
}

private data class Lens(val cell: Int, val origin: Offset, val key: Float, val digit: Int) {
    fun digitAt(p: Offset): Int {
        val x = ((p.x - origin.x) / key)
        val y = ((p.y - origin.y) / key)
        // A little slack around the edges, so a sloppy slide still lands.
        if (x < -0.4f || y < -0.4f || x >= 3.4f || y >= 3.15f) return 0
        return y.toInt().coerceIn(0, 2) * 3 + x.toInt().coerceIn(0, 2) + 1
    }
}

private fun DrawScope.drawCell(
    c: Int, look: BoardLook, accent: Accent, palette: Palette, geo: Geometry, waves: Waves?,
    black: List<TextLayoutResult>, medium: List<TextLayoutResult>,
    small: List<TextLayoutResult>, smallBold: List<TextLayoutResult>,
) {
    val topLeft = Offset(geo.left(c), geo.top(c))
    val size = Size(geo.cell, geo.cell)
    val value = look.values[c]
    val selected = look.selected
    val explaining = look.pattern.isNotEmpty()
    val strong = c == selected || c in look.pattern
    var fill = palette.cell
    var ink = if (look.givens[c] != 0) palette.ink else palette.entry
    when {
        look.hidden -> Unit
        strong -> { fill = accent.fill; ink = accent.ink }
        look.heat != null && look.heat[c] >= 0f -> {
            fill = lerp(palette.cell, accent.fill, 0.08f + look.heat[c] * 0.92f)
            ink = if (look.heat[c] > 0.55f) accent.ink else palette.ink
        }
        c in look.secondPattern -> fill = lerp(palette.cell, palette.ink, 0.28f)
        c in look.region -> fill = lerp(palette.cell, accent.fill, 0.2f)
        !explaining && look.sameDigit != 0 && value == look.sameDigit -> fill = lerp(palette.cell, accent.fill, 0.5f)
        selected != null && Grid.sees(selected, c) -> fill = lerp(palette.cell, accent.fill, 0.16f)
    }
    if (fill != accent.fill && look.sameDigit != 0 && value == look.sameDigit && look.heat == null) ink = palette.ink
    waves?.tint(c)?.let { (color, amount) -> fill = lerp(fill, color, amount * 0.85f) }
    drawRect(fill, topLeft, size)
    if (look.hidden) return

    if (value != 0) {
        val wrong = c in look.wrong
        val layout = (if (look.givens[c] != 0) black else medium)[value - 1]
        val color = if (wrong && !strong) palette.error else ink
        drawText(
            layout, color,
            topLeft + Offset((geo.cell - layout.size.width) / 2, (geo.cell - layout.size.height) / 2),
        )
        if (wrong) {
            val m = geo.cell * 0.18f
            drawLine(
                color, topLeft + Offset(m, geo.cell - m), topLeft + Offset(geo.cell - m, m), geo.hair * 2.5f,
            )
        }
    } else if (look.notes.isNotEmpty() && look.notes[c] != 0) {
        for (d in Grid.digits(look.notes[c])) {
            val struck = look.strikes.any { it.cell == c && it.digit == d }
            val hot = struck || strong && d in look.patternDigits || look.sameDigit == d
            val layout = (if (hot) smallBold else small)[d - 1]
            val center = topLeft + Offset(
                geo.cell * (0.2f + (d - 1) % 3 * 0.3f), geo.cell * (0.2f + (d - 1) / 3 * 0.3f),
            )
            val color = when {
                struck -> palette.error
                strong -> accent.ink
                hot -> palette.ink
                else -> palette.muted
            }
            drawText(layout, color, center - Offset(layout.size.width / 2f, layout.size.height / 2f))
            if (struck) {
                val r = geo.cell * 0.15f
                drawLine(color, center + Offset(-r, r), center + Offset(r, -r), geo.hair * 1.8f)
            }
        }
    }
    if (c in look.flagged) {
        val w = geo.hair * 3
        drawRect(palette.error, topLeft + Offset(w / 2, w / 2), Size(geo.cell - w, geo.cell - w), style = Stroke(w))
    }
}

private fun DrawScope.drawLens(l: Lens, accent: Accent, palette: Palette, digits: List<TextLayoutResult>) {
    val edge = 3.dp.toPx()
    drawRect(palette.ink, l.origin - Offset(edge, edge), Size(l.key * 3 + edge * 2, l.key * 3 + edge * 2))
    for (d in 1..9) {
        val at = l.origin + Offset((d - 1) % 3 * l.key, (d - 1) / 3 * l.key)
        val on = d == l.digit
        drawRect(if (on) accent.fill else palette.cell, at + Offset(1f, 1f), Size(l.key - 2f, l.key - 2f))
        val t = digits[d - 1]
        drawText(
            t, if (on) accent.ink else palette.ink,
            at + Offset((l.key - t.size.width) / 2, (l.key - t.size.height) / 2),
        )
    }
}

/** Invisible nodes that let TalkBack read and choose each cell. */
@Composable
private fun CellSemantics(look: BoardLook, geo: Geometry, onTap: (Int) -> Unit) {
    val density = LocalDensity.current
    val res = LocalResources.current
    val empty = stringResource(R.string.a11y_empty)
    val wrong = stringResource(R.string.a11y_wrong)
    val cell = with(density) { geo.cell.toDp() }
    for (c in 0..80) {
        val place = res.getString(R.string.cell_name, c / 9 + 1, c % 9 + 1)
        val content = when {
            look.hidden || look.values[c] == 0 -> empty
            c in look.wrong -> "${look.values[c]}, $wrong"
            else -> look.values[c].toString()
        }
        Box(
            with(density) { Modifier.offset(geo.left(c).toDp(), geo.top(c).toDp()) }.size(cell).semantics {
                contentDescription = "$place: $content"
                selected = look.selected == c
                onClick { onTap(c); true }
            },
        )
    }
}
