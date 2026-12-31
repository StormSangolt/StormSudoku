package no.storm.sudoku

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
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
    val palette = LocalPalette.current
    var level by remember { mutableStateOf(model.history.maxByOrNull { it.finishedAt }?.level ?: Level.EASY) }
    val rounds = remember(level, model.history) { model.history.filter { it.level == level }.sortedBy { it.finishedAt } }
    val accent = palette.accent(level)

    Page(stringResource(R.string.stats), model::back) {
        Row(Modifier.fillMaxWidth()) {
            for (l in Level.entries) {
                val a = palette.accent(l)
                val on = l == level
                Column(
                    Modifier.weight(1f).press { level = l }.semantics { selected = on },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.fillMaxWidth().height(34.dp), Alignment.BottomCenter) {
                        Box(Modifier.fillMaxWidth().height(if (on) 34.dp else 12.dp).background(a.fill))
                    }
                    Label(
                        stringResource(l.title), Type.small, Modifier.padding(vertical = 8.dp, horizontal = 2.dp),
                        if (on) palette.ink else palette.muted, TextAlign.Center, maxLines = 1,
                    )
                }
            }
        }
        if (rounds.isEmpty()) {
            Label(
                stringResource(R.string.stats_empty, stringResource(level.title)),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
            )
            Block(stringResource(R.string.play), Modifier.fillMaxWidth(), accent.fill, accent.ink) { model.playAgain(level) }
            return@Page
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
        drawPath(path, palette.ink, style = Stroke(2.dp.toPx(), join = StrokeJoin.Round))
        val p = point(shown)
        drawRect(palette.line, Offset(p.x, r), Size(1.dp.toPx(), h))
        drawCircle(palette.ground, r + 2.dp.toPx(), p)
        drawCircle(palette.ink, r, p)
        drawCircle(accent.fill, r - 1.5.dp.toPx(), p)
    }
}
