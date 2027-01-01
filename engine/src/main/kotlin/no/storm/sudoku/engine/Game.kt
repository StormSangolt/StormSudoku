package no.storm.sudoku.engine

import kotlinx.serialization.Serializable

@Serializable
enum class EventKind {
    /** The right digit, placed by the player. */
    PLACE,
    WRONG,
    CLEAR,

    /** A digit that came back through undo. */
    RESTORE,

    /** The "show the number" tip. Rounds from before version 1.6 filled the digit in as well. */
    REVEAL,
    NUDGE,
    EXPLAIN,
    CHECK;

    val isTip get() = this >= REVEAL
}

@Serializable
data class Event(val t: Long, val kind: EventKind, val cell: Int = -1, val digit: Int = 0) {
    /** Tips and erased cells carry no digit. */
    val setsCell get() = digit != 0
}

@Serializable
data class Snapshot(val values: List<Int>, val notes: List<Int>)

@Serializable
data class Game(
    val id: String,
    val level: Level,
    val givens: List<Int>,
    val solution: List<Int>,
    val dailyDay: Long? = null,
    val values: List<Int> = givens,
    /** Candidate masks written by the player. */
    val notes: List<Int> = List(81) { 0 },
    /** Candidates ruled out by explained steps, so that the next explanation moves on. */
    val ruledOut: List<Int> = List(81) { 0 },
    val elapsed: Long = 0,
    val mistakes: Int = 0,
    /** The player hit the limit and chose to carry on. */
    val pastLimit: Boolean = false,
    val events: List<Event> = emptyList(),
    val history: List<Snapshot> = emptyList(),
) {
    val isSolved get() = values == solution
    val limitReached get() = mistakes >= MISTAKE_LIMIT && !pastLimit
    val tipCount get() = events.count { it.kind.isTip }
    val hasStarted get() = events.isNotEmpty() || notes.any { it != 0 }

    fun isGiven(cell: Int) = givens[cell] != 0
    fun isWrong(cell: Int) = values[cell] != 0 && values[cell] != solution[cell]
    fun isLocked(cell: Int) = values[cell] == solution[cell]
    fun wrongCells(): Set<Int> = Grid.CELLS.filter(::isWrong).toSet()
    fun remaining(digit: Int) = 9 - Grid.CELLS.count { values[it] == digit && solution[it] == digit }

    /** Correct digits are locked; entering the same wrong digit again takes it away. */
    fun enter(cell: Int, digit: Int, tidyNotes: Boolean = true): Game = when {
        isLocked(cell) || limitReached -> this
        values[cell] == digit -> erase(cell)
        digit == solution[cell] -> fill(cell, digit, EventKind.PLACE, tidyNotes)
        else -> remember().copy(
            values = values.with(cell, digit),
            mistakes = mistakes + 1,
            events = events + Event(elapsed, EventKind.WRONG, cell, digit),
        )
    }

    /** Solved cells in the same row, column or box that already hold [digit]. */
    fun noteBlockers(cell: Int, digit: Int): List<Int> =
        Grid.peers[cell].filter { values[it] == digit && isLocked(it) }

    /** A note can always be taken away, but only added where the digit is still possible. */
    fun toggleNote(cell: Int, digit: Int): Game =
        if (values[cell] != 0 || limitReached) this
        else if (notes[cell] and Grid.bit(digit) == 0 && noteBlockers(cell, digit).isNotEmpty()) this
        else remember().copy(notes = notes.with(cell, notes[cell] xor Grid.bit(digit)))

    /** Writes every possible digit in every open cell, minus what explained steps have ruled out. */
    fun fillNotes(): Game {
        val all = liveCandidates()
        return if (limitReached || all == notes) this else remember().copy(notes = all)
    }

    fun erase(cell: Int): Game = when {
        isLocked(cell) -> this
        values[cell] != 0 -> remember().copy(
            values = values.with(cell, 0),
            events = events + Event(elapsed, EventKind.CLEAR, cell),
        )
        notes[cell] != 0 -> remember().copy(notes = notes.with(cell, 0))
        else -> this
    }

    fun undo(): Game {
        val last = history.lastOrNull() ?: return this
        val changes = Grid.CELLS.filter { values[it] != last.values[it] }.map {
            if (last.values[it] == 0) Event(elapsed, EventKind.CLEAR, it)
            else Event(elapsed, EventKind.RESTORE, it, last.values[it])
        }
        return copy(values = last.values, notes = last.notes, history = history.dropLast(1), events = events + changes)
    }

    fun continuePastLimit() = copy(pastLimit = true)

    fun restart() = Game(id, level, givens, solution, dailyDay)

    // Tips

    private fun solver(): Solver {
        val v = IntArray(81) { if (isLocked(it)) values[it] else 0 }
        val c = Grid.candidates(v)
        for (i in Grid.CELLS) c[i] = c[i] and ruledOut[i].inv()
        return Solver(v, c)
    }

    /** What a person could logically do next on this board. */
    fun nextStep(): Step? = solver().next()

    /** Candidates to draw next to an explanation. */
    fun liveCandidates(): List<Int> = solver().cand.toList()

    fun logTip(kind: EventKind, cell: Int = -1) = copy(events = events + Event(elapsed, kind, cell))

    /** Carries out an explained step: fills the cell, or removes the candidates from the notes. */
    fun carryOut(step: Step, tidyNotes: Boolean = true): Game {
        if (step.isPlacement) return fill(step.placeCell, step.placeDigit, EventKind.PLACE, tidyNotes)
        val n = notes.toMutableList()
        val r = ruledOut.toMutableList()
        for (e in step.eliminations) {
            n[e.cell] = n[e.cell] and Grid.bit(e.digit).inv()
            r[e.cell] = r[e.cell] or Grid.bit(e.digit)
        }
        return (if (n != notes) remember() else this).copy(notes = n, ruledOut = r)
    }

    /** The digits already on the board that make [step] true. */
    fun proof(step: Step): Proof = solver().proof(step)

    /** Why [cell] can be filled right now, or null when other steps must come first. */
    fun singleAt(cell: Int): Step? = solver().singleAt(cell)

    /** The cell the "show the number" tip points at: [preferred] when it is open, else the next logical one. */
    fun revealTarget(preferred: Int?): Int? {
        if (preferred != null && !isLocked(preferred)) return preferred
        val s = solver()
        while (true) {
            val step = s.next() ?: break
            if (step.isPlacement) return step.placeCell
            s.apply(step)
        }
        return Grid.CELLS.firstOrNull { !isLocked(it) }
    }

    /** Wrong digits, and cells whose notes leave out the right digit. */
    fun problems(): List<Int> = Grid.CELLS.filter {
        isWrong(it) || values[it] == 0 && notes[it] != 0 && notes[it] and Grid.bit(solution[it]) == 0
    }

    private fun fill(cell: Int, digit: Int, kind: EventKind, tidyNotes: Boolean): Game {
        val n = notes.toMutableList()
        n[cell] = 0
        if (tidyNotes) for (p in Grid.peers[cell]) n[p] = n[p] and Grid.bit(digit).inv()
        return remember().copy(
            values = values.with(cell, digit),
            notes = n,
            events = events + Event(elapsed, kind, cell, digit),
        )
    }

    private fun remember() = copy(history = (history + Snapshot(values, notes)).takeLast(MAX_UNDO))

    companion object {
        const val MISTAKE_LIMIT = 4
        private const val MAX_UNDO = 200

        fun new(id: String, level: Level, givens: IntArray, dailyDay: Long? = null) =
            Game(id, level, givens.toList(), BruteForce.solve(givens)!!.toList(), dailyDay)

        private fun List<Int>.with(i: Int, v: Int) = toMutableList().also { it[i] = v }
    }
}
