package no.storm.sudoku

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import no.storm.sudoku.engine.Game
import no.storm.sudoku.engine.Level

@Composable
fun HomeScreen(model: AppModel) {
    StatusBarInk(!LocalPalette.current.dark)
    val suggested = model.suggested
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label("StormSudoku", Type.title, Modifier.weight(1f), maxLines = 1)
        }
        Daily(model)
        for (level in Level.entries) LevelBand(model, level, level == suggested)
        Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars)) {
            Tab(R.string.school, Modifier.weight(1f)) { model.open(Screen.School) }
            Tab(R.string.stats, Modifier.weight(1f)) { model.open(Screen.Stats) }
            Tab(R.string.options, Modifier.weight(1f)) { model.open(Screen.Options) }
        }
    }
}

@Composable
private fun Tab(text: Int, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.press(onClick = onClick).heightIn(min = 60.dp), Alignment.Center) {
        Label(stringResource(text), Type.strong, maxLines = 1)
    }
}

/** This week, one square a day. Today's square is the way in. */
@Composable
private fun Daily(model: AppModel) {
    val palette = LocalPalette.current
    val game = model.boards.getValue(AppModel.DAILY)
    val result = model.dailyResult
    val done = remember(model.history) { model.history.mapNotNull { it.dailyDay }.toSet() }
    Row(
        Modifier.fillMaxWidth().press {
            if (result != null) model.open(Screen.Result(result.id, false)) else model.play(AppModel.DAILY)
        }.padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Label(stringResource(R.string.daily), Type.strong)
            val status = when {
                result != null -> stringResource(R.string.daily_done, result.score)
                game.hasStarted -> stringResource(R.string.resume_at, time(game.elapsed))
                else -> stringResource(game.level.title)
            }
            val streak = model.streak
            Label(
                if (streak > 0) status + " · " + pluralStringResource(R.plurals.streak, streak, streak) else status,
                Type.small, color = palette.muted,
            )
        }
        Canvas(Modifier.size(136.dp, 28.dp)) {
            val s = 16.dp.toPx()
            val today = 28.dp.toPx()
            for (i in 0..6) {
                val day = model.today - 6 + i
                val level = no.storm.sudoku.engine.PuzzleBank.dailyLevel(day)
                val w = if (i == 6) today else s
                val at = Offset(i * (s + 2.dp.toPx()), size.height - w)
                val fill = when {
                    day in done || i == 6 -> palette.accent(level).fill
                    else -> palette.line
                }
                drawRect(fill, at, Size(w, w))
                if (i == 6 && day in done) {
                    val m = w * 0.3f
                    drawRect(palette.accent(level).ink, at + Offset(m, m), Size(w - 2 * m, w - 2 * m))
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.LevelBand(model: AppModel, level: Level, suggested: Boolean) {
    val accent = LocalPalette.current.accent(level)
    val game = model.boards.getValue(level.name)
    val best = remember(model.history) { model.history.filter { it.level == level }.minOfOrNull { it.elapsed } }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val weight by animateFloatAsState(if (suggested && shown) 1.55f else 1f, spring(0.7f, 220f), label = "band")
    Row(
        Modifier.weight(weight).fillMaxWidth().background(accent.fill)
            .press { model.play(level.name) }.padding(start = 20.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), Arrangement.Center) {
            Label(stringResource(level.title), Type.display, color = accent.ink, maxLines = 1)
            val line = listOfNotNull(
                if (suggested) stringResource(R.string.suits_you) else null,
                when {
                    game.hasStarted -> stringResource(R.string.resume_at, time(game.elapsed))
                    best != null -> stringResource(R.string.best, time(best))
                    else -> null
                },
            ).joinToString(" · ")
            if (line.isNotEmpty()) Label(line, Type.small, color = accent.ink, maxLines = 2)
        }
        DotBoard(
            game, accent.ink,
            Modifier.padding(vertical = 10.dp).sizeIn(maxWidth = 120.dp, maxHeight = 120.dp)
                .fillMaxHeight().aspectRatio(1f, matchHeightConstraintsFirst = true).sharedBoard(level.name),
        )
    }
}

/** The real board in miniature: solid squares are digits already in place, faint ones are open. */
@Composable
private fun DotBoard(game: Game, ink: Color, modifier: Modifier) = Canvas(modifier) {
    val gap = size.width * 0.045f
    val step = (size.width - gap * 2) / 9
    for (c in 0..80) {
        val x = c % 9 * step + c % 9 / 3 * gap
        val y = c / 9 * step + c / 27 * gap
        drawRect(
            ink, Offset(x, y), Size(step * 0.8f, step * 0.8f),
            alpha = if (game.values[c] != 0) 1f else 0.2f,
        )
    }
}
