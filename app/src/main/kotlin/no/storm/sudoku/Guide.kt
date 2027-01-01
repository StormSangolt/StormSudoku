package no.storm.sudoku

import android.content.res.Resources
import no.storm.sudoku.engine.Grid
import no.storm.sudoku.engine.Proof
import no.storm.sudoku.engine.Step
import no.storm.sudoku.engine.Technique.*

/** One page of an explanation: what to read, and what the board shows meanwhile. */
class GuidePage(val text: String, val look: BoardLook)

/** Takes a step apart: the idea, what to look for on this board, and what follows from it. */
fun Resources.guide(panel: Panel.Explain, base: BoardLook): List<GuidePage> {
    val step = panel.step
    val region = Grid.cellsIn(step.tintedUnits())
    fun look(
        notes: List<Int> = emptyList(), pattern: Set<Int> = emptySet(), second: Set<Int> = emptySet(),
        proof: Proof? = null, ghosts: Map<Int, Int> = emptyMap(),
    ) = base.plain().copy(
        notes = notes, pattern = pattern, secondPattern = second, region = region,
        patternDigits = step.digits.toSet(), flagged = proof?.blockers.orEmpty(),
        closed = proof?.closed.orEmpty(), ghosts = ghosts,
    )

    val cells = step.cells.toSet()
    val idea = GuidePage(getString(step.technique.lesson), look())
    val evidence = GuidePage(
        evidence(step, panel),
        when (step.technique) {
            // The place itself is for the player to spot.
            HIDDEN_SINGLE -> look(proof = panel.proof)
            FULL_HOUSE, NAKED_SINGLE, POINTING, CLAIMING, HIDDEN_PAIR, HIDDEN_TRIPLE, X_WING, SWORDFISH, SKYSCRAPER ->
                look(pattern = cells, proof = panel.proof)
            NAKED_PAIR, NAKED_TRIPLE, XY_WING -> look(panel.candidates, cells)
            COLORING -> look(panel.candidates, cells, step.otherCells.toSet())
            XY_CHAIN -> look(panel.candidates, cells, ghosts = step.cells.zip(chainDigits(step, panel.candidates)).toMap())
        },
    )
    val conclusion = GuidePage(
        explain(step) + if (step.isPlacement) " " + getString(R.string.g_enter) else "",
        base.plain().copy(notes = if (step.isPlacement) emptyList() else panel.candidates).showing(step),
    )
    return listOf(idea, evidence, conclusion)
}

/** A naked single has no unit of its own; what matters is everything its cell can see. */
private fun Step.tintedUnits(): List<Int> =
    if (technique == NAKED_SINGLE) Grid.unitsOf[placeCell].toList() else searchUnits

private fun Resources.evidence(step: Step, panel: Panel.Explain): String {
    val digits = digits(step.digits)
    val where = units(step.searchUnits)
    val first = step.cells[0]
    return when (step.technique) {
        FULL_HOUSE -> getString(R.string.g_full_house, where)
        NAKED_SINGLE -> getString(R.string.g_naked_single, cell(first)) +
            if (panel.proof.complete) "" else " " + getString(R.string.g_earlier)
        HIDDEN_SINGLE -> search(panel.proof, digits, where) + " " + getString(R.string.g_where)
        POINTING, CLAIMING -> search(panel.proof, digits, where) + " " + getString(R.string.g_locked, units(step.coverUnits))
        HIDDEN_PAIR, HIDDEN_TRIPLE -> search(panel.proof, digits, where) + " " + getString(R.string.g_hidden_set)
        X_WING, SWORDFISH -> search(panel.proof, digits, where) + " " +
            getString(R.string.g_fish, units(step.coverUnits))
        SKYSCRAPER -> search(panel.proof, digits, where) + " " + getString(R.string.g_skyscraper)
        NAKED_PAIR, NAKED_TRIPLE -> getString(R.string.g_naked_set, where, digits)
        XY_WING -> {
            val (a, b) = Grid.digits(panel.candidates[first])
            val (one, two) = step.cells.drop(1).sortedBy { panel.candidates[it] and Grid.bit(a) == 0 }
            getString(R.string.g_xy_wing, cell(first), a, b, cell(one), cell(two), step.digits[0])
        }
        COLORING -> getString(R.string.g_coloring, digits)
        XY_CHAIN -> getString(
            R.string.g_xy_chain, cell(first), digits, chainDigits(step, panel.candidates).joinToString(), cell(step.cells.last()),
        )
    }
}

private fun Resources.search(proof: Proof, digits: String, where: String): String = when {
    proof.closed.isEmpty() -> getString(R.string.g_search_full, digits, where)
    proof.blockers.isEmpty() -> getString(R.string.g_search_earlier, digits, where)
    proof.complete -> getString(R.string.g_search, digits, where)
    else -> getString(R.string.g_search, digits, where) + " " + getString(R.string.g_earlier)
}

/** What each cell of a chain becomes if the first one is not the digit the chain is about. */
private fun chainDigits(step: Step, candidates: List<Int>): List<Int> {
    var out = step.digits[0]
    return step.cells.map { c ->
        out = Grid.lowestDigit(candidates[c] and Grid.bit(out).inv())
        out
    }
}
