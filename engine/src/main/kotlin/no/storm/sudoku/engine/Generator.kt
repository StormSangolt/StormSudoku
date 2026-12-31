package no.storm.sudoku.engine

import kotlin.random.Random

data class Rating(val hardest: Technique, val steps: List<Step>)

object Generator {
    private val clues = mapOf(
        Level.EASY to 36..42,
        Level.MEDIUM to 29..33,
        Level.HARD to 24..29,
        Level.EXPERT to 22..28,
        Level.EXTREME to 22..28,
    )

    /** Null when the puzzle cannot be solved with the techniques the app teaches. */
    fun rate(givens: IntArray): Rating? {
        val solver = Solver(givens)
        val steps = solver.solve()
        if (!solver.isSolved || steps.isEmpty()) return null
        return Rating(steps.maxOf { it.technique }, steps)
    }

    /** One attempt at a puzzle of [level]; most attempts at the harder levels miss and return null. */
    fun attempt(level: Level, random: Random): IntArray? {
        val solution = BruteForce.solve(IntArray(81), random)!!
        val target = clues.getValue(level).random(random)
        val puzzle = solution.copyOf()
        var left = 81
        // Remove in 180 degree rotational pairs for a balanced look.
        for (c in (0..40).shuffled(random)) {
            if (left <= target) break
            val mirror = 80 - c
            val saved = puzzle[c] to puzzle[mirror]
            puzzle[c] = 0
            puzzle[mirror] = 0
            val fine = BruteForce.count(puzzle) == 1 && (level > Level.MEDIUM || withinLevel(puzzle, level))
            if (fine) left -= if (c == mirror) 1 else 2
            else {
                puzzle[c] = saved.first
                puzzle[mirror] = saved.second
            }
        }
        if (left !in clues.getValue(level).let { it.first - 1..it.last }) return null
        val rating = rate(puzzle) ?: return null
        return puzzle.takeIf { rating.hardest.level == level }
    }

    private fun withinLevel(puzzle: IntArray, level: Level): Boolean {
        val rating = rate(puzzle) ?: return false
        return rating.hardest.level <= level
    }

    /**
     * Relabels digits and moves rows, columns and bands around. The result looks like a new puzzle
     * but needs exactly the same techniques.
     */
    fun shuffle(puzzle: IntArray, random: Random): IntArray {
        val digits = listOf(0) + (1..9).shuffled(random)
        val rows = lineOrder(random)
        val cols = lineOrder(random)
        val flip = random.nextBoolean()
        return IntArray(81) { c ->
            val r = rows[c / 9]
            val k = cols[c % 9]
            digits[puzzle[if (flip) k * 9 + r else r * 9 + k]]
        }
    }

    private fun lineOrder(random: Random) =
        (0..2).shuffled(random).flatMap { band -> (0..2).shuffled(random).map { band * 3 + it } }
}
