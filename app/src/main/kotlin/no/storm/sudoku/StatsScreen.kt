package no.storm.sudoku

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import no.storm.sudoku.engine.Level
import no.storm.sudoku.engine.Scoring
import no.storm.sudoku.engine.Summary
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private const val CHART_ROUNDS = 20
private const val LIST_ROUNDS = 50

@Composable
fun StatsScreen(model: AppModel) {
    val level = model.statsLevel
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val pull = remember { Animatable(0f) }
    fun show(next: Level) {
        if (next == model.statsLevel) return
        model.statsLevel = next
        model.feedback.play(Cue.TICK, view, model.settings)
    }
    // Swipe anywhere to change level. The charts and the scale take their own drags first.
    val swipe = Modifier.pointerInput(Unit) {
        val far = 64.dp.toPx()
        val speed = VelocityTracker()
        fun settle(step: Int) {
            scope.launch { pull.animateTo(0f, spring(0.8f, 500f)) }
            Level.entries.getOrNull(model.statsLevel.ordinal + step)?.let(::show)
        }
        var way = 0f
        detectHorizontalDragGestures(
            onDragStart = {
                way = 0f
                speed.resetTracking()
            },
            onDragCancel = { settle(0) },
            onDragEnd = {
                val fling = speed.calculateVelocity().x
                settle(
                    when {
                        way < -far || (way < 0 && fling < -900f) -> 1
                        way > far || (way > 0 && fling > 900f) -> -1
                        else -> 0
                    },
                )
            },
        ) { change, by ->
            change.consume()
            speed.addPosition(change.uptimeMillis, change.position)
            way += by
            // Past the first and last level the page only gives a little.
            val open = Level.entries.getOrNull(model.statsLevel.ordinal + if (way < 0) 1 else -1) != null
            scope.launch { pull.snapTo(way * if (open) 0.5f else 0.15f) }
        }
    }

    Page(stringResource(R.string.stats), modifier = swipe) {
        var finger by remember { mutableStateOf<Float?>(null) }
        val marker by animateFloatAsState(finger ?: level.ordinal.toFloat(), spring(0.8f, 900f), label = "marker")
        LevelScale(
            marker, Modifier.padding(horizontal = 8.dp),
            onSlide = { at ->
                finger = at
                val under = at?.let { Level.entries[it.roundToInt()] }
                if (under != null) show(under)
            },
        ) { model.statsLevel = it }
        AnimatedContent(
            level, Modifier.graphicsLayer { translationX = pull.value },
            transitionSpec = {
                val way = if (targetState > initialState) 1 else -1
                (slideInHorizontally(spring(0.88f, 420f)) { it * way / 2 } + fadeIn(tween(200, 40))) togetherWith
                    (slideOutHorizontally(spring(1f, 420f)) { -it * way / 2 } + fadeOut(tween(110))) using SizeTransform(clip = false)
            },
            label = "level",
        ) { Rounds(model, it) }
    }
}

@Composable
private fun Rounds(model: AppModel, level: Level) {
    val palette = LocalPalette.current
    val accent = palette.accent
    val rounds = remember(level, model.history) { model.history.filter { it.level == level }.sortedBy { it.finishedAt } }
    Column(Modifier.fillMaxWidth()) {
        Label(stringResource(level.title), Type.display, Modifier.padding(horizontal = 20.dp).padding(top = 18.dp))
        if (rounds.isEmpty()) {
            Label(
                stringResource(R.string.stats_empty, stringResource(level.title)),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
            )
            Block(stringResource(R.string.play), Modifier.fillMaxWidth().padding(horizontal = 8.dp), accent.fill, accent.ink) { model.playAgain(level) }
            return@Column
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)) {
            val m = Modifier.weight(1f)
            Figure(R.string.s_rounds, rounds.size.toString(), m)
            Figure(R.string.s_best, time(rounds.minOf { it.elapsed }), m)
            Figure(R.string.s_score, rounds.map { it.score }.average().roundToInt().toString(), m)
        }
        val recent = rounds.takeLast(CHART_ROUNDS)
        if (recent.size >= 2) {
            Trend(R.string.c_points, recent, accent, { it.score.toFloat() }, 100f, { it.toInt().toString() })
            Trend(R.string.c_time, recent, accent, { it.elapsed.toFloat() }, null, { time(it.toLong()) })
            Trend(R.string.c_mistakes, recent, accent, { it.mistakes.toFloat() }, null, { it.toInt().toString() })
        } else Label(
            stringResource(R.string.stats_one), modifier = Modifier.padding(horizontal = 20.dp), color = palette.muted,
        )
        Label(stringResource(R.string.all_rounds), Type.title, Modifier.padding(start = 20.dp, top = 28.dp, bottom = 6.dp))
        for (s in rounds.asReversed().take(LIST_ROUNDS)) Row(
            Modifier.fillMaxWidth().press { model.open(Screen.Result(s.id, false)) }.heightIn(min = 52.dp).padding(horizontal = 20.dp),
            Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
        ) {
            Label(Scoring.grade(s.score).name, Type.title)
            Column(Modifier.weight(1f)) {
                Label(day(s), Type.body)
                Label(
                    pluralStringResource(R.plurals.mistakes, s.mistakes, s.mistakes) + " · " +
                        pluralStringResource(R.plurals.tips_used, s.tips, s.tips),
                    Type.small, color = palette.muted,
                )
            }
            Label(time(s.elapsed), Type.strong)
        }
    }
}

@Composable
private fun day(s: Summary): String {
    val locale = LocalConfiguration.current.locales[0]
    return remember(s, locale) {
        DateTimeFormatter.ofPattern("d. MMM HH:mm", locale)
            .format(Instant.ofEpochMilli(s.finishedAt).atZone(ZoneId.systemDefault()))
    }
}

@Composable
private fun Figure(title: Int, value: String, modifier: Modifier) = Column(modifier) {
    Label(stringResource(title), Type.small, color = LocalPalette.current.muted)
    Label(value, Type.display, maxLines = 1)
}

/** One measure over the latest rounds. Touch or drag to read a single round. */
@Composable
private fun Trend(
    title: Int, rounds: List<Summary>, accent: Accent,
    value: (Summary) -> Float, ceiling: Float?, format: (Float) -> String,
) {
    val palette = LocalPalette.current
    var picked by remember(rounds) { mutableStateOf<Int?>(null) }
    val shown = picked ?: rounds.lastIndex
    val top = ceiling ?: rounds.maxOf(value).coerceAtLeast(1f)
    val name = stringResource(title)
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Label(name, Type.strong, Modifier.weight(1f))
        Label(day(rounds[shown]), Type.small, Modifier.padding(end = 10.dp), palette.muted)
        Label(format(value(rounds[shown])), Type.strong)
    }
    val description = name + ": " + rounds.joinToString { format(value(it)) }
    Canvas(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp).height(88.dp)
            .semantics { contentDescription = description }
            .pointerInput(rounds) {
                fun at(x: Float) = (x / size.width * rounds.lastIndex).roundToInt().coerceIn(0, rounds.lastIndex)
                detectTapGestures { picked = at(it.x) }
            }
            .pointerInput(rounds) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    picked = (change.position.x / size.width * rounds.lastIndex).roundToInt().coerceIn(0, rounds.lastIndex)
                }
            },
    ) {
        val r = 5.dp.toPx()
        val h = size.height - 2 * r
        fun point(i: Int) = Offset(
            r + (size.width - 2 * r) * i / rounds.lastIndex,
            r + h * (1 - value(rounds[i]) / top),
        )
        for (y in listOf(r, r + h)) drawRect(palette.line, Offset(0f, y), Size(size.width, 1.dp.toPx()))
        val path = Path().apply {
            for (i in rounds.indices) point(i).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) }
        }
        drawPath(path, accent.fill, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        val p = point(shown)
        drawRect(palette.line, Offset(p.x, r), Size(1.dp.toPx(), h))
        drawCircle(palette.ground, r + 2.dp.toPx(), p)
        drawCircle(accent.fill, r, p)
    }
}
