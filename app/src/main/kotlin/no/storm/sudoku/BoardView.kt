package no.storm.sudoku

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.abs
import kotlin.math.max
import no.storm.sudoku.engine.Elimination
import no.storm.sudoku.engine.Grid
import no.storm.sudoku.engine.Step

/** The cell in the middle of the board. */
const val CENTER = 40

private const val HOLD_MILLIS = 240L

/** Everything the board can show at once. The same view serves play, lessons and replay. */
data class BoardLook(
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
    /** Open cells that are ruled out, marked with a cross. */
    val closed: Set<Int> = emptySet(),
    /** Digits shown in a cell without being entered. */
    val ghosts: Map<Int, Int> = emptyMap(),
    /** 0..1 per cell, or -1 for no value. */
    val heat: List<Float>? = null,
    val hidden: Boolean = false,
) {
    /** Only the digits, as a start for marking something else. */
    fun plain() = BoardLook(values, givens, wrong)

    /** The full picture of [step]: its pattern, where it lies and what it rules out. */
    fun showing(step: Step) = copy(
        pattern = step.cells.toSet(), secondPattern = step.otherCells.toSet(), region = step.regionCells(),
        patternDigits = step.digits.toSet(), strikes = step.eliminations.toSet(),
    )
}

fun Step.regionCells(): Set<Int> = Grid.cellsIn(units)

/** Short-lived motion on the board: gusts that roll out from a cell, and digits that land. */
class Waves {
    private class Wave(val origin: Int, val cells: Set<Int>, val progress: Animatable<Float, *>)

    private val active = mutableStateListOf<Wave>()
    private var landing by mutableStateOf(-1)
    private val size = Animatable(1f)

    suspend fun run(origin: Int, cells: Set<Int>, millis: Int) {
        val wave = Wave(origin, cells, Animatable(0f))
        active += wave
        try {
            wave.progress.animateTo(1f, tween(millis, easing = LinearEasing))
        } finally {
            active -= wave
        }
    }

    suspend fun land(cell: Int) {
        landing = cell
        size.snapTo(1.55f)
        size.animateTo(1f, spring(0.5f, 900f))
        landing = -1
    }

    fun scaleOf(cell: Int) = if (cell == landing) size.value else 1f

    fun tint(cell: Int): Float = active.maxOfOrNull { w ->
        if (cell !in w.cells) 0f
        else {
            val d = max(abs(Grid.row(cell) - Grid.row(w.origin)), abs(Grid.col(cell) - Grid.col(w.origin))).toFloat()
            val x = w.progress.value * 12f - d
            if (x < 0f || x > 4f) 0f else if (x < 1f) x else (4f - x) / 3f
        }
    } ?: 0f
}

/**
 * @param onSlide called when a digit was picked by holding a cell and sliding to it. Null turns it off.
 */
@Composable
fun BoardView(
    look: BoardLook,
    modifier: Modifier = Modifier,
    waves: Waves? = null,
    onTap: ((Int) -> Unit)? = null,
    canSlide: (Int) -> Boolean = { true },
    onSlide: ((Int, Int) -> Unit)? = null,
    onLens: () -> Unit = {},
) {
    val palette = LocalPalette.current
    val accent = palette.accent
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
        val digits = remember(side) { DigitSets(measurer, density, geo.cell) }

        // The marker glides to the next cell instead of jumping.
        val marker = remember(geo) { Animatable(geo.topLeft(look.selected ?: CENTER), Offset.VectorConverter) }
        var wasSelected by remember { mutableStateOf(look.selected != null) }
        LaunchedEffect(look.selected, geo) {
            val target = look.selected?.let(geo::topLeft)
            if (target != null) {
                if (wasSelected) marker.animateTo(target, spring(0.78f, 1400f)) else marker.snapTo(target)
            }
            wasSelected = target != null
        }

        val touch = if (onTap == null) Modifier else Modifier.pointerInput(geo) {
            boardGestures(
                geo,
                onTap = { tap?.invoke(it) },
                canSlide = { slide != null && slidable(it) },
                onLens = { next ->
                    if (next != null && next.digit != lens?.digit && (lens == null || next.digit != 0)) lensMoved()
                    lens = next
                },
                onSlide = { cell, digit -> slide?.invoke(cell, digit) },
            )
        }

        Canvas(Modifier.fillMaxSize().then(touch)) {
            for (b in 0..8) {
                val corner = geo.topLeft(b / 3 * 27 + b % 3 * 3)
                drawRoundRect(
                    palette.cell, corner, Size(geo.block, geo.block), CornerRadius(geo.cell * 0.3f), alpha = 0.86f,
                )
                // Four points hold the cells apart; no grid is needed.
                for (k in 0..3) drawCircle(
                    palette.line, geo.hair * 1.3f, corner + Offset(geo.cell * (1 + k % 2), geo.cell * (1 + k / 2)),
                )
            }
            for (c in Grid.CELLS) drawFill(c, look, accent, palette, geo, waves)
            if (look.selected != null && !look.hidden) drawRoundRect(
                accent.fill, marker.value + Offset(geo.hair, geo.hair),
                Size(geo.cell - geo.hair * 2, geo.cell - geo.hair * 2), CornerRadius(geo.cell * 0.26f),
            )
            if (!look.hidden) for (c in Grid.CELLS) {
                val size = waves?.scaleOf(c) ?: 1f
                scale(size, geo.topLeft(c) + Offset(geo.cell / 2, geo.cell / 2)) {
                    drawContent(c, look, accent, palette, geo, digits)
                }
            }
        }
        if (onTap != null) CellSemantics(look, geo, onTap)
        lens?.let { l -> Canvas(Modifier.fillMaxSize()) { drawLens(l, accent, palette, digits.lens) } }
    }
}

/** The digits 1 to 9, measured once in each size and weight the board needs. */
private class DigitSets(private val measurer: TextMeasurer, density: Density, cell: Float) {
    private val digit = with(density) { (cell * 0.62f).toSp() }.let { Type.digit.copy(fontSize = it, lineHeight = it) }
    private val note = with(density) { (cell * 0.25f).toSp() }.let { Type.body.copy(fontSize = it, lineHeight = it) }

    val given = measure(digit.copy(fontWeight = FontWeight.Bold))
    val entered = measure(digit)
    val notePlain = measure(note)
    val noteStrong = measure(note.copy(fontWeight = FontWeight.Bold))
    val lens = with(density) { 26.dp.toSp() }
        .let { measure(Type.digit.copy(fontSize = it, lineHeight = it, fontWeight = FontWeight.Bold)) }

    private fun measure(style: TextStyle): List<TextLayoutResult> = (1..9).map { measurer.measure(it.toString(), style) }
}

private class Geometry(private val side: Float, val hair: Float) {
    val gap = hair * 4
    val cell = (side - gap * 2) / 9
    val block = cell * 3
    private fun at(i: Int) = i * cell + i / 3 * gap
    fun left(c: Int) = at(Grid.col(c))
    fun top(c: Int) = at(Grid.row(c))
    fun topLeft(c: Int) = Offset(left(c), top(c))

    /** Nine keys above [cell], or below it near the top of the board. */
    fun lensAt(cell: Int, key: Float): Lens {
        val left = (left(cell) + this.cell / 2 - key * 1.5f).coerceIn(0f, side - key * 3)
        val top = if (top(cell) < key * 1.2f) top(cell) + this.cell + key * 0.3f else top(cell) - key * 3.3f
        return Lens(Offset(left, top), key, 0)
    }

    fun cellAt(p: Offset): Int? {
        val n = (0..8).lastOrNull { at(it) <= p.x } ?: return null
        val r = (0..8).lastOrNull { at(it) <= p.y } ?: return null
        return r * 9 + n
    }
}

private data class Lens(val origin: Offset, val key: Float, val digit: Int) {
    fun digitAt(p: Offset): Int {
        val x = ((p.x - origin.x) / key)
        val y = ((p.y - origin.y) / key)
        // A little slack around the edges, so a sloppy slide still lands.
        if (x < -0.4f || y < -0.4f || x >= 3.4f || y >= 3.15f) return 0
        return y.toInt().coerceIn(0, 2) * 3 + x.toInt().coerceIn(0, 2) + 1
    }
}

/**
 * A tap chooses a cell at once. Holding it opens the lens, and the digit under the finger when it lifts
 * is the one picked. [onLens] gets every change of the lens, and null when it closes.
 */
private suspend fun PointerInputScope.boardGestures(
    geo: Geometry, onTap: (Int) -> Unit, canSlide: (Int) -> Boolean, onLens: (Lens?) -> Unit, onSlide: (Int, Int) -> Unit,
) = awaitEachGesture {
    val down = awaitFirstDown()
    val cell = geo.cellAt(down.position) ?: return@awaitEachGesture
    down.consume()
    onTap(cell)
    val held = withTimeoutOrNull(HOLD_MILLIS) {
        while (true) {
            val change = awaitPointerEvent().changes.first()
            if (!change.pressed) break
            if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop * 1.5f) break
        }
    } == null
    if (!held || !canSlide(cell)) return@awaitEachGesture
    var lens = geo.lensAt(cell, 58.dp.toPx())
    onLens(lens)
    try {
        while (true) {
            val change = awaitPointerEvent().changes.first()
            change.consume()
            val digit = lens.digitAt(change.position)
            if (digit != lens.digit) {
                lens = lens.copy(digit = digit)
                onLens(lens)
            }
            if (!change.pressed) {
                if (digit != 0) onSlide(cell, digit)
                break
            }
        }
    } finally {
        onLens(null)
    }
}

private fun BoardLook.inkFor(c: Int, accent: Accent, palette: Palette): Color = when {
    c == selected || c in pattern -> accent.ink
    heat != null && heat[c] > 0.5f -> accent.ink
    c in wrong -> palette.error
    heat != null || givens[c] != 0 -> palette.ink
    else -> palette.entry
}

private fun DrawScope.drawFill(c: Int, look: BoardLook, accent: Accent, palette: Palette, geo: Geometry, waves: Waves?) {
    val selected = look.selected
    val explaining = look.pattern.isNotEmpty()
    var amount = when {
        look.hidden -> 0f
        c in look.pattern -> 1f
        look.heat != null -> if (look.heat[c] >= 0f) 0.1f + look.heat[c] * 0.9f else 0f
        c in look.secondPattern -> 0.42f
        c in look.region -> 0.13f
        !explaining && look.sameDigit != 0 && look.values[c] == look.sameDigit -> 0.32f
        selected != null && Grid.sees(selected, c) -> 0.1f
        else -> 0f
    }
    waves?.tint(c)?.let { amount += (0.8f - amount).coerceAtLeast(0f) * it }
    // Faint tints use the ink, since a bright accent turns muddy on a dark board.
    if (amount > 0f) drawRoundRect(
        if (amount <= 0.13f && look.heat == null) palette.ink else accent.fill, geo.topLeft(c) + Offset(geo.hair, geo.hair),
        Size(geo.cell - geo.hair * 2, geo.cell - geo.hair * 2), CornerRadius(geo.cell * 0.26f), alpha = amount,
    )
}

private fun DrawScope.drawContent(
    c: Int, look: BoardLook, accent: Accent, palette: Palette, geo: Geometry, digits: DigitSets,
) {
    val topLeft = geo.topLeft(c)
    val value = look.values[c]
    val strong = c == look.selected || c in look.pattern
    val ink = look.inkFor(c, accent, palette)
    if (value != 0) {
        val layout = (if (look.givens[c] != 0) digits.given else digits.entered)[value - 1]
        drawCentered(layout, ink, topLeft, geo.cell)
        if (c in look.wrong) {
            val m = geo.cell * 0.2f
            drawLine(
                ink, topLeft + Offset(m, geo.cell - m), topLeft + Offset(geo.cell - m, m), geo.hair * 2.2f, StrokeCap.Round,
            )
        }
    } else if (c in look.ghosts) {
        drawCentered(digits.entered[look.ghosts.getValue(c) - 1], ink, topLeft, geo.cell, alpha = 0.62f)
    } else if (c in look.closed) {
        val m = geo.cell * 0.36f
        val pen = geo.hair * 1.8f
        drawLine(palette.muted, topLeft + Offset(m, m), topLeft + Offset(geo.cell - m, geo.cell - m), pen, StrokeCap.Round)
        drawLine(palette.muted, topLeft + Offset(m, geo.cell - m), topLeft + Offset(geo.cell - m, m), pen, StrokeCap.Round)
    } else if (look.notes.isNotEmpty() && look.notes[c] != 0) {
        for (d in Grid.digits(look.notes[c])) {
            val struck = Elimination(c, d) in look.strikes
            val hot = struck || strong && d in look.patternDigits || look.sameDigit == d
            val layout = (if (hot) digits.noteStrong else digits.notePlain)[d - 1]
            val center = topLeft + Offset(
                geo.cell * (0.21f + (d - 1) % 3 * 0.29f), geo.cell * (0.21f + (d - 1) / 3 * 0.29f),
            )
            val color = when {
                struck -> palette.error
                strong -> accent.ink
                hot -> palette.ink
                else -> palette.muted
            }
            drawText(layout, color, center - Offset(layout.size.width / 2f, layout.size.height / 2f))
            if (struck) {
                val r = geo.cell * 0.14f
                drawLine(color, center + Offset(-r, r), center + Offset(r, -r), geo.hair * 1.7f, StrokeCap.Round)
            }
        }
    }
    if (c in look.flagged) {
        val w = geo.hair * 2.5f
        drawRoundRect(
            palette.ink, topLeft + Offset(w, w), Size(geo.cell - w * 2, geo.cell - w * 2),
            CornerRadius(geo.cell * 0.24f), Stroke(w),
        )
    }
}

private fun DrawScope.drawLens(l: Lens, accent: Accent, palette: Palette, digits: List<TextLayoutResult>) {
    val edge = 6.dp.toPx()
    val round = CornerRadius(22.dp.toPx())
    val at = l.origin - Offset(edge, edge)
    val size = Size(l.key * 3 + edge * 2, l.key * 3 + edge * 2)
    drawRoundRect(palette.ink, at, size, round)
    for (d in 1..9) {
        val key = l.origin + Offset((d - 1) % 3 * l.key, (d - 1) / 3 * l.key)
        val on = d == l.digit
        if (on) drawRoundRect(accent.fill, key, Size(l.key, l.key), CornerRadius(17.dp.toPx()))
        if (on) drawRoundRect(accent.ink, key, Size(l.key, l.key), CornerRadius(17.dp.toPx()), Stroke(2.dp.toPx()))
        drawCentered(digits[d - 1], if (on) accent.ink else palette.ground, key, l.key)
    }
}

/** Draws [text] in the middle of a square with its corner at [topLeft]. */
private fun DrawScope.drawCentered(text: TextLayoutResult, color: Color, topLeft: Offset, side: Float, alpha: Float = 1f) =
    drawText(text, color, topLeft + Offset((side - text.size.width) / 2, (side - text.size.height) / 2), alpha = alpha)

/** Invisible nodes that let TalkBack read and choose each cell. */
@Composable
private fun CellSemantics(look: BoardLook, geo: Geometry, onTap: (Int) -> Unit) {
    val density = LocalDensity.current
    val res = LocalResources.current
    val empty = stringResource(R.string.a11y_empty)
    val wrong = stringResource(R.string.a11y_wrong)
    val cell = with(density) { geo.cell.toDp() }
    for (c in Grid.CELLS) {
        val place = res.cell(c)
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
