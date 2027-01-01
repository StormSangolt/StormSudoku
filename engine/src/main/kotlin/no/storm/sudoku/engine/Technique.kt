package no.storm.sudoku.engine

import kotlinx.serialization.Serializable

@Serializable
enum class Level { EASY, MEDIUM, HARD, EXPERT, EXTREME }

/** Ordered from simplest to hardest; the solver always tries them in this order. */
@Serializable
enum class Technique(val level: Level) {
    FULL_HOUSE(Level.EASY),
    HIDDEN_SINGLE(Level.EASY),
    NAKED_SINGLE(Level.EASY),
    POINTING(Level.MEDIUM),
    CLAIMING(Level.MEDIUM),
    NAKED_PAIR(Level.HARD),
    HIDDEN_PAIR(Level.HARD),
    NAKED_TRIPLE(Level.HARD),
    HIDDEN_TRIPLE(Level.HARD),
    X_WING(Level.EXPERT),
    SKYSCRAPER(Level.EXPERT),
    XY_WING(Level.EXPERT),
    SWORDFISH(Level.EXPERT),
    COLORING(Level.EXTREME),
    XY_CHAIN(Level.EXTREME);

    val isSingle get() = this <= NAKED_SINGLE
}

/**
 * What to look at to see for yourself that a step holds.
 *
 * [closed] are the open cells that cannot take the digit, and [blockers] the solved digits that close
 * them. For a naked single [blockers] are the digits its cell already sees. It is not [complete] when
 * earlier steps ruled something out too.
 */
data class Proof(val blockers: Set<Int>, val closed: Set<Int>, val complete: Boolean)

data class Elimination(val cell: Int, val digit: Int)

/**
 * One logical deduction.
 *
 * [cells] is the pattern itself. Its order carries meaning for some techniques:
 * XY_WING puts the pivot first, XY_CHAIN lists the chain from end to end, and
 * SKYSCRAPER lists the two roof cells followed by the two base cells.
 * COLORING uses [cells] and [otherCells] for the two colours.
 */
data class Step(
    val technique: Technique,
    val cells: List<Int>,
    val digits: List<Int>,
    val units: List<Int> = emptyList(),
    val otherCells: List<Int> = emptyList(),
    val placeCell: Int = -1,
    val placeDigit: Int = 0,
    val eliminations: List<Elimination> = emptyList(),
) {
    val isPlacement get() = placeCell >= 0

    /** The units to search to find the pattern, without the ones that only matter for the conclusion. */
    val searchUnits: List<Int>
        get() = when (technique) {
            Technique.POINTING, Technique.CLAIMING -> units.take(1)
            Technique.X_WING, Technique.SWORDFISH -> units.take(units.size / 2)
            else -> units
        }

    /** The units the pattern clears. Empty when they are the same ones that were searched. */
    val coverUnits get() = units.drop(searchUnits.size)

    companion object {
        /** A step that fills [cell]. [unit] is the row, column or box that shows it, if one does. */
        fun place(technique: Technique, cell: Int, digit: Int, unit: Int? = null) =
            Step(technique, listOf(cell), listOf(digit), listOfNotNull(unit), placeCell = cell, placeDigit = digit)
    }
}
