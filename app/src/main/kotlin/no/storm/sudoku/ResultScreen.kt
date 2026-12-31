package no.storm.sudoku

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import no.storm.sudoku.engine.Analyst
import no.storm.sudoku.engine.EventKind
import no.storm.sudoku.engine.Fluency
import no.storm.sudoku.engine.Game
import no.storm.sudoku.engine.Placement
import no.storm.sudoku.engine.Report
import no.storm.sudoku.engine.Scoring
import kotlin.math.sqrt

@Composable
fun ResultScreen(model: AppModel, id: String, fresh: Boolean) {
    val palette = LocalPalette.current
    val game = remember(id) { model.finished(id) }
    if (game == null) {
        Page(stringResource(R.string.round), model::back) {
            Label(stringResource(R.string.round_missing), modifier = Modifier.padding(20.dp))
        }
        return
    }
    val accent = palette.accent
    StatusBarInk(!palette.dark)
    val report by produceState<Report?>(null, id) { value = withContext(Dispatchers.Default) { Analyst.report(game) } }
    var at by remember { mutableFloatStateOf(1f) }

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val r = report
            // The weather of the round: a clean one is still air, a rough one a storm.
            val summary = remember(id) { Analyst.summary(game, 0) }
            Box(Modifier.fillMaxWidth()) {
                Isobars({ 1.15f - summary.score / 100f }, palette.ink, Modifier.matchParentSize(), Offset(0.78f, 0.42f))
                Column(Modifier.statusBarsPadding().widthIn(max = 620.dp).fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BackArrow(palette.ink, model::back)
                        Label(stringResource(game.level.title), Type.title, color = palette.ink)
                    }
                    Row(Modifier.padding(start = 16.dp, end = 20.dp, top = 24.dp, bottom = 12.dp), verticalAlignment = Alignment.Bottom) {
                        Label(Scoring.grade(summary.score).name, Type.huge, color = palette.ink)
                        Column(Modifier.padding(start = 18.dp, bottom = 10.dp)) {
                            Label(stringResource(Scoring.grade(summary.score).verdict), Type.title, color = palette.ink)
                            Label(stringResource(R.string.points_of, summary.score), Type.body, color = palette.ink)
                            Label(time(game.elapsed), Type.body, color = palette.ink)
                        }
                    }
                }
            }
            if (r != null) Column(Modifier.widthIn(max = 620.dp).fillMaxWidth()) {
                Verdict(model, game, r)
                PointsRow(r, game)
                Heading(R.string.replay)
                Label(
                    stringResource(R.string.replay_text), Type.small,
                    Modifier.padding(horizontal = 20.dp).padding(bottom = 10.dp), palette.muted,
                )
                Replay(game, r, accent, at) { at = it }
                Stuck(game, r) { at = it }
                Techniques(model, r)
            }
        }
        Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars).padding(if (fresh) 8.dp else 0.dp), Arrangement.spacedBy(8.dp)) {
            if (fresh) {
                Block(stringResource(R.string.home), Modifier.weight(1f), onClick = model::home)
                val next = model.suggested
                Block(
                    stringResource(R.string.next_board, stringResource(next.title)),
                    Modifier.weight(1.6f), accent.fill, accent.ink,
                ) { model.playAgain(next) }
            }
        }
    }
}

@Composable
private fun Heading(text: Int) =
    Label(stringResource(text), Type.title, Modifier.padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 6.dp))

/** Two or three plain sentences: how it compared, what cost the most, what to practise. */
@Composable
private fun Verdict(model: AppModel, game: Game, r: Report) {
    val earlier = remember(model.history) {
        val own = model.history.firstOrNull { it.id == game.id }
        model.history.filter { it.level == game.level && it.id != game.id && it.finishedAt < (own?.finishedAt ?: Long.MAX_VALUE) }
    }
    val lines = buildList {
        if (earlier.isEmpty()) add(stringResource(R.string.v_first))
        else {
            val best = earlier.minOf { it.elapsed }
            val usual = earlier.map { it.elapsed }.sorted()[earlier.size / 2]
            add(
                when {
                    game.elapsed < best -> stringResource(R.string.v_record, time(best - game.elapsed))
                    game.elapsed <= usual -> stringResource(R.string.v_faster, time(usual - game.elapsed))
                    else -> stringResource(R.string.v_slower, time(game.elapsed - usual))
                },
            )
        }
        val lost = listOf(
            R.string.v_cost_time to Scoring.MAX_TIME - r.timePoints,
            R.string.v_cost_mistakes to Scoring.MAX_ACCURACY - r.accuracyPoints,
            R.string.v_cost_tips to Scoring.MAX_SOLO - r.soloPoints,
        ).maxBy { it.second }
        add(if (lost.second == 0) stringResource(R.string.v_perfect) else stringResource(lost.first, lost.second))
        r.practice?.let { add(stringResource(R.string.v_practice, stringResource(it.title))) }
    }
    Label(lines.joinToString(" "), modifier = Modifier.padding(horizontal = 20.dp).padding(top = 20.dp))
}

@Composable
private fun PointsRow(r: Report, game: Game) {
    val tips = game.events.count { it.kind.isTip }
    Row(Modifier.fillMaxWidth().padding(20.dp), Arrangement.spacedBy(16.dp)) {
        val m = Modifier.weight(1f)
        Points(R.string.p_time, r.timePoints, Scoring.MAX_TIME, time(game.elapsed), m)
        Points(
            R.string.p_accuracy, r.accuracyPoints, Scoring.MAX_ACCURACY,
            pluralStringResource(R.plurals.mistakes, game.mistakes, game.mistakes), m,
        )
        Points(R.string.p_solo, r.soloPoints, Scoring.MAX_SOLO, pluralStringResource(R.plurals.tips_used, tips, tips), m)
    }
}

@Composable
private fun Points(title: Int, got: Int, of: Int, detail: String, modifier: Modifier) {
    val palette = LocalPalette.current
    Column(modifier) {
        Label(stringResource(title), Type.small, color = palette.muted)
        Label("$got/$of", Type.title)
        Canvas(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(6.dp)) {
            val y = size.height / 2
            drawLine(palette.line, Offset(y, y), Offset(size.width - y, y), size.height, StrokeCap.Round)
            if (got > 0) drawLine(
                palette.accent.fill, Offset(y, y), Offset((size.width * got / of - y).coerceAtLeast(y), y), size.height, StrokeCap.Round,
            )
        }
        Label(detail, Type.small)
    }
}

/** Scrub through the round. Cells darken with the time they took; the strip shows every pause. */
@Composable
private fun Replay(game: Game, r: Report, accent: Accent, at: Float, onScrub: (Float) -> Unit) {
    val palette = LocalPalette.current
    val res = LocalResources.current
    val total = game.elapsed.coerceAtLeast(1)
    val now = (at * total).toLong()
    val longest = remember(r) { r.placements.maxOf { it.think }.coerceAtLeast(1) }
    val events = remember(game) { game.events.filter { it.kind.setsCell || it.kind == EventKind.CLEAR } }
    val values = remember(now, game) {
        game.givens.toMutableList().also { v -> for (e in events) if (e.t <= now) v[e.cell] = e.digit }
    }
    val heat = remember(now, r) {
        FloatArray(81) { -1f }.also { h ->
            for (p in r.placements) if (p.t <= now) h[p.cell] = sqrt(p.think.toFloat() / longest)
        }
    }
    val latest = r.placements.lastOrNull { it.t <= now }
    BoardView(
        BoardLook(
            values, game.givens, (0..80).filter { values[it] != 0 && values[it] != game.solution[it] }.toSet(), heat = heat,
            flagged = if (at < 1f && latest != null) setOf(latest.cell) else emptySet(),
        ),
        accent, Modifier.fillMaxWidth().padding(horizontal = 8.dp),
    )
    val position = stringResource(R.string.replay_position, time(now))
    Canvas(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 14.dp).height(96.dp)
            .semantics {
                contentDescription = position
                progressBarRangeInfo = ProgressBarRangeInfo(at, 0f..1f)
                setProgress { onScrub(it.coerceIn(0f, 1f)); true }
            }
            .pointerInput(Unit) { detectTapGestures { onScrub((it.x / size.width).coerceIn(0f, 1f)) } }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    onScrub((change.position.x / size.width).coerceIn(0f, 1f))
                }
            },
    ) {
        // A pause climbs until the digit is placed, so width and height both show how long it was.
        val base = size.height - 14.dp.toPx()
        val seen = at * size.width
        val peaks = Path().apply {
            moveTo(0f, base)
            for (p in r.placements) {
                val from = (p.t - p.think).toFloat() / total * size.width
                val x = p.t.toFloat() / total * size.width
                val h = (base - 3.dp.toPx()) * (p.think.toFloat() / longest).coerceAtLeast(0.05f)
                lineTo(from, base)
                lineTo(x, base - h)
                lineTo(x, base)
            }
            close()
        }
        drawPath(peaks, palette.line)
        clipRect(right = seen) { drawPath(peaks, accent.fill) }
        drawLine(palette.line, Offset(0f, base), Offset(size.width, base), 1.dp.toPx())
        for (e in game.events) if (e.kind == EventKind.WRONG || e.kind.isTip) {
            val x = e.t.toFloat() / total * (size.width - 6.dp.toPx())
            val y = base + 6.dp.toPx()
            val s = 6.dp.toPx()
            if (e.kind == EventKind.WRONG) drawLine(palette.ink, Offset(x, y + s), Offset(x + s, y), 2.5.dp.toPx(), StrokeCap.Round)
            else drawCircle(palette.ink, s / 2, Offset(x + s / 2, y + s / 2))
        }
        val x = at * size.width
        drawRect(palette.ink, Offset((x - 1.dp.toPx()).coerceAtMost(size.width - 2.dp.toPx()), 0f), Size(2.dp.toPx(), size.height))
    }
    val text = if (latest == null || at >= 1f) stringResource(R.string.replay_legend)
    else stringResource(R.string.replay_now, time(now), latest.digit, res.cell(latest.cell), time(latest.think))
    Label(text, Type.small, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), palette.muted)
}

@Composable
private fun Stuck(game: Game, r: Report, onShow: (Float) -> Unit) {
    val palette = LocalPalette.current
    Heading(R.string.stuck)
    if (r.stuck.isEmpty()) {
        Label(stringResource(R.string.stuck_none), modifier = Modifier.padding(horizontal = 20.dp))
        return
    }
    for (p in r.stuck) Row(
        Modifier.fillMaxWidth().press { onShow(p.t.toFloat() / game.elapsed.coerceAtLeast(1)) }
            .padding(horizontal = 20.dp, vertical = 10.dp),
        Arrangement.spacedBy(16.dp),
    ) {
        Label(time(p.think), Type.title)
        Column(Modifier.weight(1f)) {
            Label(LocalResources.current.stuckText(p))
            val extra = buildList {
                if (p.mistakes > 0) add(pluralStringResource(R.plurals.mistakes, p.mistakes, p.mistakes))
                if (p.tips.isNotEmpty()) add(pluralStringResource(R.plurals.tips_used, p.tips.size, p.tips.size))
            }
            if (extra.isNotEmpty()) Label(extra.joinToString(" · "), Type.small, color = palette.muted)
        }
    }
}

private fun android.content.res.Resources.stuckText(p: Placement): String {
    val t = p.technique ?: return getString(R.string.stuck_guess, p.digit, cell(p.cell))
    return getString(R.string.stuck_line, p.digit, cell(p.cell), getString(t.title).lowercase().replace("x-w", "X-w").replace("xy-", "XY-"))
}

@Composable
private fun Techniques(model: AppModel, r: Report) {
    val palette = LocalPalette.current
    Heading(R.string.techniques_used)
    for (t in r.techniques) Row(
        Modifier.fillMaxWidth().press { model.open(Screen.Learn(t.technique)) }.padding(horizontal = 20.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WindBarb(t.technique.level, palette.ink, Modifier.size(24.dp))
        Label(stringResource(t.technique.title), Type.body, Modifier.weight(1f).padding(start = 12.dp))
        val status = when (t.fluency) {
            Fluency.FLUENT -> R.string.f_fluent
            Fluency.SLOW -> R.string.f_slow
            Fluency.HELPED -> R.string.f_helped
        }
        Label(
            "${t.times} × · " + stringResource(status), Type.small,
            color = if (t.fluency == Fluency.FLUENT) palette.muted else palette.ink,
        )
    }
    Spacer(Modifier.height(28.dp))
}
