package no.storm.sudoku

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import no.storm.sudoku.engine.Level
import no.storm.sudoku.engine.PuzzleBank
import no.storm.sudoku.engine.Step
import no.storm.sudoku.engine.Technique

@Composable
fun SchoolScreen(model: AppModel) {
    val palette = LocalPalette.current
    Page(stringResource(R.string.school), model::back) {
        Label(
            stringResource(R.string.school_text), modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp),
            color = palette.muted,
        )
        for (level in Level.entries) {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 20.dp, top = 18.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WindBarb(level, palette.ink, Modifier.size(26.dp))
                Label(stringResource(level.title), Type.title, Modifier.padding(start = 10.dp).semantics { heading() })
            }
            for (pair in Technique.entries.filter { it.level == level }.chunked(2)) Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(bottom = 8.dp), Arrangement.spacedBy(8.dp),
            ) {
                for (t in pair) TechniqueTile(t, t in model.settings.lessonsDone, Modifier.weight(1f)) { model.open(Screen.Learn(t)) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** Shows the shape of the technique itself, taken from its first example. */
@Composable
private fun TechniqueTile(technique: Technique, done: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val step = remember(technique) { PuzzleBank.lessons.getValue(technique)[0].step }
    val region = remember(step) { step.regionCells() }
    Row(
        modifier.press(onClick = onClick).background(palette.cell, Soft).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(54.dp)) {
            val gap = 2.dp.toPx()
            val u = (size.width - gap * 2) / 9
            for (c in 0..80) {
                val center = Offset((c % 9 + 0.5f) * u + c % 9 / 3 * gap, (c / 9 + 0.5f) * u + c / 27 * gap)
                val hit = c in step.cells
                val out = step.eliminations.any { it.cell == c } || c in step.otherCells
                when {
                    hit -> drawCircle(palette.accent.fill, u * 0.62f, center)
                    out -> drawCircle(palette.ink, u * 0.42f, center, style = Stroke(1.3.dp.toPx()))
                    else -> drawCircle(palette.ink, u * 0.16f, center, alpha = if (c in region) 0.75f else 0.28f)
                }
            }
        }
        Column(Modifier.padding(start = 12.dp)) {
            Label(stringResource(technique.title), Type.strong, maxLines = 2)
            if (done) Label(stringResource(R.string.lesson_done), Type.small, color = palette.muted)
        }
    }
}

/** Example 0 is explained; the ones after are for the player to find. */
@Composable
fun LearnScreen(model: AppModel, technique: Technique) {
    val palette = LocalPalette.current
    val accent = palette.accent
    val res = LocalResources.current
    val view = LocalView.current
    val lessons = remember(technique) { PuzzleBank.lessons.getValue(technique) }
    var index by remember { mutableIntStateOf(0) }
    val lesson = lessons[index]
    var found by remember(index) { mutableStateOf<Step?>(if (index == 0) lesson.step else null) }
    var missed by remember(index) { mutableStateOf<Int?>(null) }

    Page(stringResource(technique.title), model::back) {
        val values = remember(index) { lesson.values.toList() }
        val cand = remember(index) { lesson.cand.toList() }
        // Plain singles are found by looking at digits, so candidates would only be noise.
        val notes = if (technique.isSingle && technique != Technique.NAKED_SINGLE) emptyList() else cand
        val base = BoardLook(values, values, notes = notes, selected = missed)
        val step = found
        val look = if (step == null) base else {
            val shown = if (step.isPlacement && index > 0) values.toMutableList().also { it[step.placeCell] = step.placeDigit } else values
            BoardLook(shown, values, notes = notes).let { b ->
                BoardLook(
                    b.values, b.givens, notes = notes, pattern = step.cells.toSet(), secondPattern = step.otherCells.toSet(),
                    region = step.regionCells(), patternDigits = step.digits.toSet(), strikes = step.eliminations.toSet(),
                )
            }
        }
        BoardView(
            look, accent, Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            onTap = if (step != null) null else { cell ->
                if (values[cell] == 0) {
                    val hit = lesson.answer(cell)
                    if (hit != null) {
                        found = hit
                        model.feedback.play(Cue.UNIT, view, model.settings)
                        model.update(model.settings.copy(lessonsDone = model.settings.lessonsDone + technique))
                    } else {
                        missed = cell
                        model.feedback.play(Cue.WRONG, view, model.settings)
                    }
                }
            },
        )
        val text = when {
            index == 0 -> stringResource(technique.lesson) + "\n\n" + res.explain(lesson.step)
            step != null -> stringResource(R.string.lesson_right) + " " + res.explain(step)
            missed != null -> stringResource(R.string.lesson_wrong)
            else -> stringResource(if (technique.isSingle) R.string.lesson_find_place else R.string.lesson_find_strike)
        }
        Label(text, modifier = Modifier.padding(20.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), Arrangement.spacedBy(8.dp)) {
            if (step == null) Block(stringResource(R.string.lesson_show), Modifier.weight(1f)) { found = lesson.step }
            else if (index < lessons.lastIndex) Block(
                stringResource(if (index == 0) R.string.lesson_try else R.string.lesson_next),
                Modifier.weight(1f), accent.fill, accent.ink,
            ) { index++ }
            else Block(stringResource(R.string.lesson_finish), Modifier.weight(1f), accent.fill, accent.ink, model::back)
        }
        Spacer(Modifier.height(16.dp))
    }
}
