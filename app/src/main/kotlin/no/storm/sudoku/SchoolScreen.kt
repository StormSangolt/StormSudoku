package no.storm.sudoku

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
            val accent = palette.accent(level)
            Box(Modifier.fillMaxWidth().background(accent.fill).padding(horizontal = 20.dp, vertical = 6.dp)) {
                Label(stringResource(level.title), Type.strong, Modifier.semantics { heading() }, accent.ink)
            }
            for (t in Technique.entries.filter { it.level == level }) Row(
                Modifier.fillMaxWidth().press { model.open(Screen.Learn(t)) }.heightIn(min = 54.dp).padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Label(stringResource(t.title), Type.body, Modifier.weight(1f))
                if (t in model.settings.lessonsDone) Label(stringResource(R.string.lesson_done), Type.small, color = palette.muted)
            }
        }
    }
}

/** Example 0 is explained; the ones after are for the player to find. */
@Composable
fun LearnScreen(model: AppModel, technique: Technique) {
    val palette = LocalPalette.current
    val accent = palette.accent(technique.level)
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
            look, accent, Modifier.fillMaxWidth().padding(horizontal = 4.dp),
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
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), Arrangement.spacedBy(1.dp)) {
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
