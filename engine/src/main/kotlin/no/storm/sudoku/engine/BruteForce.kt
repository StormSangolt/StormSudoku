package no.storm.sudoku.engine

import kotlin.random.Random

/** Bitmask backtracking search, used for uniqueness checks and for filling grids. */
object BruteForce {
    fun solve(values: IntArray, random: Random? = null): IntArray? {
        val search = Search(values, 1, random)
        search.run()
        return search.solution
    }

    /** Counts solutions, stopping at [limit]. */
    fun count(values: IntArray, limit: Int = 2): Int = Search(values, limit, null).also { it.run() }.found

    private class Search(values: IntArray, val limit: Int, val random: Random?) {
        val v = values.copyOf()
        val rows = IntArray(9)
        val cols = IntArray(9)
        val boxes = IntArray(9)
        var found = 0
        var solution: IntArray? = null
        var valid = true

        init {
            for (c in Grid.CELLS) if (v[c] != 0) {
                val b = Grid.bit(v[c])
                if ((rows[Grid.row(c)] or cols[Grid.col(c)] or boxes[Grid.box(c)]) and b != 0) valid = false
                toggle(c, b)
            }
        }

        fun toggle(c: Int, b: Int) {
            rows[Grid.row(c)] = rows[Grid.row(c)] xor b
            cols[Grid.col(c)] = cols[Grid.col(c)] xor b
            boxes[Grid.box(c)] = boxes[Grid.box(c)] xor b
        }

        fun run() {
            if (!valid) return
            var best = -1
            var bestMask = 0
            var bestCount = 10
            for (c in Grid.CELLS) if (v[c] == 0) {
                val m = Grid.ALL and (rows[Grid.row(c)] or cols[Grid.col(c)] or boxes[Grid.box(c)]).inv()
                val n = m.countOneBits()
                if (n < bestCount) {
                    best = c; bestMask = m; bestCount = n
                    if (n <= 1) break
                }
            }
            if (best < 0) {
                found++
                if (solution == null) solution = v.copyOf()
                return
            }
            var options = Grid.digits(bestMask)
            if (random != null) options = options.shuffled(random)
            for (d in options) {
                val b = Grid.bit(d)
                v[best] = d
                toggle(best, b)
                run()
                toggle(best, b)
                v[best] = 0
                if (found >= limit) return
            }
        }
    }
}
