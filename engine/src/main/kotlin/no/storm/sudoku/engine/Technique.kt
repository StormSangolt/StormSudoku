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
}
