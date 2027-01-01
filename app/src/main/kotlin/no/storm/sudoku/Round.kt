package no.storm.sudoku

import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import no.storm.sudoku.engine.Game
import no.storm.sudoku.engine.Grid
import no.storm.sudoku.engine.Step

/**
 * What the player has in hand while the board in [slot] is open: the chosen cell, the locked digit and so
 * on. Every move goes through here, so that it gets its sound, vibration and motion.
 */
@Stable
class Round(
    private val model: AppModel, private val slot: String, private val view: View, private val scope: CoroutineScope,
) {
    val waves = Waves()

    /** How far the board is knocked aside by a mistake, in dp. */
    val shake = Animatable(0f)

    var selected by mutableStateOf<Int?>(null)
        private set
    var noting by mutableStateOf(false)
        private set

    /** The digit locked by holding its key, or 0. */
    var held by mutableIntStateOf(0)
        private set

    /** Digits that rule out the note just tried. They light up for a moment. */
    var blockers by mutableStateOf(emptySet<Int>())

    /** The board is solved and the last wave is rolling. */
    var closing by mutableStateOf(false)
        private set

    val game get() = model.boards.getValue(slot)
    private val settings get() = model.settings
    private val open get() = !closing && model.running

    /** Digits that cannot be noted in the chosen cell. */
    val impossible: Set<Int>
        get() {
            val cell = selected?.takeIf { noting && game.values[it] == 0 } ?: return emptySet()
            return (1..9).filter { game.noteBlockers(cell, it).isNotEmpty() }.toSet()
        }

    fun canSlide(cell: Int) = open && held == 0 && !game.isLocked(cell)

    fun tapCell(cell: Int) {
        if (!open) return
        model.panel = Panel.Pad
        selected = cell
        if (held != 0 && !game.isLocked(cell) && game.values[cell] != held) enter(cell, held)
    }

    fun tapDigit(digit: Int) {
        if (held != 0) hold(digit) else selected?.let { enter(it, digit) }
    }

    fun hold(digit: Int) {
        held = if (held == digit) 0 else digit
    }

    fun toggleNoting() {
        noting = !noting
    }

    fun enter(cell: Int, digit: Int) {
        if (!open) return
        model.panel = Panel.Pad
        if (!noting) return move(cell) { it.enter(cell, digit, settings.tidyNotes) }
        val adds = game.values[cell] == 0 && game.notes[cell] and Grid.bit(digit) == 0
        val inTheWay = if (adds) game.noteBlockers(cell, digit) else emptyList()
        if (inTheWay.isEmpty()) return move(cell) { it.toggleNote(cell, digit) }
        // Not a mistake, just not possible: point at the digit that rules it out.
        play(Cue.WRONG)
        blockers = inTheWay.toSet()
    }

    fun erase() {
        selected?.let { cell -> move(cell) { it.erase(cell) } }
    }

    fun undo() {
        if (!closing) model.change(slot) { it.undo() }
    }

    fun fillNotes() {
        if (closing) return
        val before = game
        val after = model.change(slot) { it.fillNotes() }
        if (after.notes == before.notes) return
        play(Cue.PLACE)
        val empty = Grid.CELLS.filter { after.values[it] == 0 }.toSet()
        scope.launch { waves.run(selected ?: CENTER, empty, 600) }
    }

    fun openTips() {
        if (!closing) model.panel = Panel.Tips
    }

    fun togglePause() {
        if (closing || model.panel == Panel.Limit) return
        model.panel = if (model.panel == Panel.Paused) Panel.Pad else Panel.Paused
    }

    /** Leaves a tip with [cell] chosen and the keys ready for a digit. */
    fun enterYourself(cell: Int) {
        noting = false
        held = 0
        selected = cell
        model.panel = Panel.Pad
    }

    /** Takes away the candidates an explained step rules out. */
    fun strikeOut(step: Step) {
        val cell = step.eliminations[0].cell
        model.panel = Panel.Pad
        selected = cell
        move(cell) { it.carryOut(step, settings.tidyNotes) }
    }

    fun continuePastLimit() {
        model.change(slot) { it.continuePastLimit() }
        model.panel = Panel.Pad
    }

    fun restart() {
        selected = null
        held = 0
        model.restart(slot)
    }

    /** A light tick under the finger, never a sound. */
    fun tick() = model.feedback.play(Cue.TICK, view, settings.copy(sound = false))

    private fun play(cue: Cue) = model.feedback.play(cue, view, settings)

    private fun move(cell: Int, edit: (Game) -> Game) {
        val before = game
        val after = model.change(slot, edit)
        when {
            after.isSolved && !before.isSolved -> close(cell)
            after.mistakes > before.mistakes -> {
                play(Cue.WRONG)
                scope.launch {
                    shake.snapTo(14f)
                    shake.animateTo(0f, spring(0.25f, 900f))
                }
            }
            after.values[cell] != before.values[cell] && after.isLocked(cell) -> celebrate(cell, after)
            after != before -> play(Cue.TICK)
        }
    }

    private fun celebrate(cell: Int, after: Game) {
        val done = Grid.unitsOf[cell].filter { u -> Grid.units[u].all(after::isLocked) }
        play(if (done.isEmpty()) Cue.PLACE else Cue.UNIT)
        scope.launch { waves.land(cell) }
        if (done.isNotEmpty()) scope.launch { waves.run(cell, Grid.cellsIn(done), 650) }
        if (held != 0 && after.remaining(held) == 0) held = 0
    }

    private fun close(cell: Int) {
        closing = true
        selected = null
        play(Cue.WIN)
        scope.launch {
            waves.run(cell, Grid.CELLS.toSet(), 1100)
            model.showResult(slot)
        }
    }
}
