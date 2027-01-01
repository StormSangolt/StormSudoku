package no.storm.sudoku

import android.content.res.Resources
import androidx.annotation.StringRes
import no.storm.sudoku.engine.Grade
import no.storm.sudoku.engine.Grid
import no.storm.sudoku.engine.Level
import no.storm.sudoku.engine.Placement
import no.storm.sudoku.engine.Step
import no.storm.sudoku.engine.Technique
import no.storm.sudoku.engine.Technique.*

// Turns engine results into sentences.

fun time(millis: Long): String {
    val s = millis / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

@get:StringRes
val Level.title
    get() = when (this) {
        Level.EASY -> R.string.level_easy
        Level.MEDIUM -> R.string.level_medium
        Level.HARD -> R.string.level_hard
        Level.EXPERT -> R.string.level_expert
        Level.EXTREME -> R.string.level_extreme
    }

@get:StringRes
val Grade.verdict
    get() = when (this) {
        Grade.A -> R.string.grade_a
        Grade.B -> R.string.grade_b
        Grade.C -> R.string.grade_c
        Grade.D -> R.string.grade_d
        Grade.E -> R.string.grade_e
        Grade.F -> R.string.grade_f
    }

@get:StringRes
val Technique.title
    get() = when (this) {
        FULL_HOUSE -> R.string.t_full_house
        HIDDEN_SINGLE -> R.string.t_hidden_single
        NAKED_SINGLE -> R.string.t_naked_single
        POINTING -> R.string.t_pointing
        CLAIMING -> R.string.t_claiming
        NAKED_PAIR -> R.string.t_naked_pair
        HIDDEN_PAIR -> R.string.t_hidden_pair
        NAKED_TRIPLE -> R.string.t_naked_triple
        HIDDEN_TRIPLE -> R.string.t_hidden_triple
        X_WING -> R.string.t_x_wing
        SKYSCRAPER -> R.string.t_skyscraper
        XY_WING -> R.string.t_xy_wing
        SWORDFISH -> R.string.t_swordfish
        COLORING -> R.string.t_coloring
        XY_CHAIN -> R.string.t_xy_chain
    }

@get:StringRes
val Technique.lesson
    get() = when (this) {
        FULL_HOUSE -> R.string.l_full_house
        HIDDEN_SINGLE -> R.string.l_hidden_single
        NAKED_SINGLE -> R.string.l_naked_single
        POINTING -> R.string.l_pointing
        CLAIMING -> R.string.l_claiming
        NAKED_PAIR -> R.string.l_naked_pair
        HIDDEN_PAIR -> R.string.l_hidden_pair
        NAKED_TRIPLE -> R.string.l_naked_triple
        HIDDEN_TRIPLE -> R.string.l_hidden_triple
        X_WING -> R.string.l_x_wing
        SKYSCRAPER -> R.string.l_skyscraper
        XY_WING -> R.string.l_xy_wing
        SWORDFISH -> R.string.l_swordfish
        COLORING -> R.string.l_coloring
        XY_CHAIN -> R.string.l_xy_chain
    }

fun Resources.unit(u: Int): String = when (u) {
    in Grid.ROWS -> getString(R.string.unit_row, u - Grid.ROWS.first + 1)
    in Grid.COLUMNS -> getString(R.string.unit_col, u - Grid.COLUMNS.first + 1)
    else -> getString(R.string.unit_box, u - Grid.BOXES.first + 1)
}

fun Resources.cell(c: Int): String = getString(R.string.cell_name, Grid.row(c) + 1, Grid.col(c) + 1)

fun Resources.join(items: List<String>): String =
    if (items.size < 2) items.joinToString()
    else getString(R.string.join_and, items.dropLast(1).joinToString(), items.last())

fun Resources.units(units: List<Int>): String = join(units.map { unit(it) })

fun Resources.digits(digits: List<Int>): String = join(digits.map { it.toString() })

private fun String.sentence() = replaceFirstChar { it.uppercase() }

fun Resources.explain(step: Step): String {
    val d = digits(step.digits)
    val struck = digits(step.eliminations.map { it.digit }.distinct().sorted())
    val u = step.units
    return when (step.technique) {
        FULL_HOUSE -> getString(R.string.e_full_house, unit(u[0]), d)
        HIDDEN_SINGLE -> getString(R.string.e_hidden_single, unit(u[0]), d, cell(step.placeCell))
        NAKED_SINGLE -> getString(R.string.e_naked_single, cell(step.placeCell), d)
        POINTING, CLAIMING -> getString(R.string.e_locked, unit(u[0]), d, unit(u[1]))
        NAKED_PAIR -> getString(R.string.e_naked_pair, unit(u[0]), d)
        NAKED_TRIPLE -> getString(R.string.e_naked_triple, unit(u[0]), d)
        HIDDEN_PAIR -> getString(R.string.e_hidden_pair, unit(u[0]), d, struck)
        HIDDEN_TRIPLE -> getString(R.string.e_hidden_triple, unit(u[0]), d, struck)
        X_WING, SWORDFISH -> getString(R.string.e_fish, units(step.searchUnits), d, units(step.coverUnits))
        SKYSCRAPER -> getString(R.string.e_skyscraper, unit(u[0]), unit(u[1]), d, cell(step.cells[0]), cell(step.cells[1]))
        XY_WING -> getString(R.string.e_xy_wing, cell(step.cells[0]), cell(step.cells[1]), cell(step.cells[2]), d)
        COLORING -> {
            val collapse = step.eliminations.all { it.cell in step.otherCells }
            getString(if (collapse) R.string.e_coloring_wrap else R.string.e_coloring_trap, d)
        }
        XY_CHAIN -> getString(R.string.e_xy_chain, cell(step.cells.first()), cell(step.cells.last()), d, step.cells.size)
    }.sentence()
}

/** The unit a small hint points at, or null when the step is spread over the board. */
private fun Step.nudgeUnit(): Int? = if (technique == NAKED_SINGLE) Grid.boxUnit(placeCell) else units.firstOrNull()

/** Points at a place without giving the deduction away. */
fun Resources.nudge(step: Step): String {
    val where = step.nudgeUnit()?.let { unit(it) }
    return when {
        step.isPlacement -> getString(R.string.nudge_place, where)
        where != null -> getString(R.string.nudge_strike, where)
        else -> getString(R.string.nudge_digit, step.digits[0])
    }
}

/** The cells that light up together with [nudge]. */
fun nudgeCells(step: Step): Set<Int> = Grid.cellsIn(listOfNotNull(step.nudgeUnit()))

/** What a long pause was about. */
fun Resources.stuck(p: Placement): String {
    val technique = p.technique ?: return getString(R.string.stuck_guess, p.digit, cell(p.cell))
    // Lower case inside a sentence, apart from the letters that are names: X-wing, XY-chain.
    val name = getString(technique.title).lowercase().replace(Regex("^xy?(?=-)")) { it.value.uppercase() }
    return getString(R.string.stuck_line, p.digit, cell(p.cell), name)
}
