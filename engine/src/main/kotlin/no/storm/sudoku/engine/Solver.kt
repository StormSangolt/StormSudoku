package no.storm.sudoku.engine

import no.storm.sudoku.engine.Grid.bit
import no.storm.sudoku.engine.Technique.*

/** Solves the way a person does: always the simplest technique that makes progress. */
class Solver(values: IntArray, candidates: IntArray = Grid.candidates(values)) {
    val values: IntArray = values.copyOf()
    val cand: IntArray = candidates.copyOf()

    val isSolved get() = values.none { it == 0 }

    fun next(): Step? = Technique.entries.firstNotNullOfOrNull(::find)

    fun apply(step: Step) {
        if (step.isPlacement) place(step.placeCell, step.placeDigit)
        for (e in step.eliminations) cand[e.cell] = cand[e.cell] and bit(e.digit).inv()
    }

    fun place(cell: Int, digit: Int) {
        values[cell] = digit
        cand[cell] = 0
        for (p in Grid.peers[cell]) cand[p] = cand[p] and bit(digit).inv()
    }

    /** Runs to the end, or until stuck. Check [isSolved] afterwards. */
    fun solve(): List<Step> = buildList {
        while (!isSolved) {
            val s = next() ?: break
            add(s)
            apply(s)
        }
    }

    fun find(t: Technique): Step? = when (t) {
        FULL_HOUSE -> fullHouse()
        HIDDEN_SINGLE -> hiddenSingle()
        NAKED_SINGLE -> nakedSingle()
        POINTING -> pointing()
        CLAIMING -> claiming()
        NAKED_PAIR -> nakedSet(2, t)
        HIDDEN_PAIR -> hiddenSet(2, t)
        NAKED_TRIPLE -> nakedSet(3, t)
        HIDDEN_TRIPLE -> hiddenSet(3, t)
        X_WING -> fish(2, t)
        SKYSCRAPER -> skyscraper()
        XY_WING -> xyWing()
        SWORDFISH -> fish(3, t)
        COLORING -> coloring()
        XY_CHAIN -> xyChain()
    }

    private fun has(cell: Int, digit: Int) = cand[cell] and bit(digit) != 0

    private fun spots(unit: Int, digit: Int): List<Int> = Grid.units[unit].filter { has(it, digit) }

    private fun removals(cells: Iterable<Int>, digit: Int) =
        cells.filter { has(it, digit) }.map { Elimination(it, digit) }

    /** Everything holding [digit] that sees all of [from]. */
    private fun seenByAll(from: List<Int>, digit: Int, except: Collection<Int> = from): List<Elimination> =
        removals(Grid.CELLS.filter { c -> c !in except && from.all { Grid.sees(it, c) } }, digit)

    /** What is already on the board that makes [step] true. */
    fun proof(step: Step): Proof {
        val blockers = mutableSetOf<Int>()
        val closed = mutableSetOf<Int>()
        var complete = true
        fun close(cells: List<Int>, digit: Int) {
            closed += cells
            var left = cells
            while (left.isNotEmpty()) {
                // As few digits as possible, so that there is less to look at.
                val best = Grid.CELLS.filter { values[it] == digit }.maxByOrNull { b -> left.count { Grid.sees(b, it) } }
                val rest = left.filter { best == null || !Grid.sees(best, it) }
                if (rest.size == left.size) {
                    complete = false
                    return
                }
                blockers += best!!
                left = rest
            }
        }
        when (step.technique) {
            NAKED_SINGLE -> for (d in 1..9) if (d != step.placeDigit) {
                val seen = Grid.peers[step.placeCell].firstOrNull { values[it] == d }
                if (seen != null) blockers += seen else complete = false
            }
            HIDDEN_SINGLE, POINTING, CLAIMING, HIDDEN_PAIR, HIDDEN_TRIPLE, X_WING, SWORDFISH, SKYSCRAPER -> {
                for (u in step.searchUnits) for (d in step.digits) {
                    close(Grid.units[u].filter { values[it] == 0 && it !in step.cells && !has(it, d) }, d)
                }
            }
            else -> {}
        }
        return Proof(blockers, closed, complete)
    }

    /** The simplest single that fills exactly [cell]. */
    fun singleAt(cell: Int): Step? {
        if (values[cell] != 0) return null
        val units = Grid.unitsOf[cell].toList()
        for (u in units) if (Grid.units[u].all { it == cell || values[it] != 0 } && cand[cell].countOneBits() == 1) {
            return Step.place(FULL_HOUSE, cell, Grid.lowestDigit(cand[cell]), u)
        }
        for (u in units.sortedDescending()) for (d in Grid.digits(cand[cell])) if (spots(u, d).size == 1) {
            return Step.place(HIDDEN_SINGLE, cell, d, u)
        }
        return if (cand[cell].countOneBits() == 1) Step.place(NAKED_SINGLE, cell, Grid.lowestDigit(cand[cell])) else null
    }

    private fun fullHouse(): Step? {
        for (u in Grid.units.indices) {
            val cell = Grid.units[u].singleOrNull { values[it] == 0 } ?: continue
            if (cand[cell].countOneBits() == 1) return Step.place(FULL_HOUSE, cell, Grid.lowestDigit(cand[cell]), u)
        }
        return null
    }

    private fun hiddenSingle(): Step? {
        // Boxes first: they are the easiest to spot by eye.
        for (u in Grid.BOXES + LINES) for (d in 1..9) {
            spots(u, d).singleOrNull()?.let { return Step.place(HIDDEN_SINGLE, it, d, u) }
        }
        return null
    }

    private fun nakedSingle(): Step? {
        val cell = Grid.CELLS.firstOrNull { cand[it].countOneBits() == 1 } ?: return null
        return Step.place(NAKED_SINGLE, cell, Grid.lowestDigit(cand[cell]))
    }

    private fun pointing(): Step? {
        for (b in Grid.BOXES) for (d in 1..9) {
            val s = spots(b, d)
            if (s.size < 2) continue
            for (line in sharedLines(s)) {
                val e = removals(Grid.units[line].filter { it !in s }, d)
                if (e.isNotEmpty()) return Step(POINTING, s, listOf(d), listOf(b, line), eliminations = e)
            }
        }
        return null
    }

    /** The row and the column that hold all of [cells], as far as there are any. */
    private fun sharedLines(cells: List<Int>): List<Int> =
        listOf(Grid.rowUnit(cells[0]), Grid.columnUnit(cells[0])).filter { line -> cells.all { it in Grid.units[line] } }

    private fun claiming(): Step? {
        for (line in LINES) for (d in 1..9) {
            val s = spots(line, d)
            if (s.size < 2 || s.any { Grid.box(it) != Grid.box(s[0]) }) continue
            val b = Grid.boxUnit(s[0])
            val e = removals(Grid.units[b].filter { it !in s }, d)
            if (e.isNotEmpty()) return Step(CLAIMING, s, listOf(d), listOf(line, b), eliminations = e)
        }
        return null
    }

    private fun nakedSet(n: Int, t: Technique): Step? {
        for (u in Grid.units.indices) {
            val open = Grid.units[u].filter { cand[it] != 0 }
            if (open.size <= n) continue
            for (set in combinations(open.filter { cand[it].countOneBits() in 2..n }, n)) {
                val mask = set.fold(0) { m, c -> m or cand[c] }
                if (mask.countOneBits() != n) continue
                // A set inside both a line and a box clears both.
                val shared = Grid.units.indices.filter { v -> set.all { it in Grid.units[v] } }
                val others = Grid.cellsIn(shared) - set.toSet()
                val e = Grid.digits(mask).flatMap { removals(others, it) }
                if (e.isNotEmpty()) return Step(t, set, Grid.digits(mask), listOf(u), eliminations = e)
            }
        }
        return null
    }

    private fun hiddenSet(n: Int, t: Technique): Step? {
        for (u in Grid.units.indices) {
            val places = (1..9).associateWith { spots(u, it) }
            for (ds in combinations((1..9).filter { places.getValue(it).size in 2..n }, n)) {
                val cells = ds.flatMap { places.getValue(it) }.distinct().sorted()
                if (cells.size != n) continue
                val e = (1..9).filter { it !in ds }.flatMap { removals(cells, it) }
                if (e.isNotEmpty()) return Step(t, cells, ds, listOf(u), eliminations = e)
            }
        }
        return null
    }

    private fun fish(n: Int, t: Technique): Step? {
        for (d in 1..9) for (byRow in listOf(true, false)) {
            val base = if (byRow) Grid.ROWS else Grid.COLUMNS
            val cross = { c: Int -> if (byRow) Grid.columnUnit(c) else Grid.rowUnit(c) }
            for (set in combinations(base.filter { spots(it, d).size in 2..n }, n)) {
                val cells = set.flatMap { spots(it, d) }
                val cover = cells.map(cross).distinct().sorted()
                if (cover.size != n) continue
                val e = removals(cover.flatMap { Grid.units[it].toList() }.filter { it !in cells }, d)
                if (e.isNotEmpty()) return Step(t, cells, listOf(d), set + cover, eliminations = e)
            }
        }
        return null
    }

    private fun skyscraper(): Step? {
        for (d in 1..9) for (byRow in listOf(true, false)) {
            val base = (if (byRow) Grid.ROWS else Grid.COLUMNS).filter { spots(it, d).size == 2 }
            for ((u1, u2) in combinations(base, 2)) {
                val a = spots(u1, d)
                val b = spots(u2, d)
                for (i in 0..1) for (j in 0..1) {
                    val aligned = if (byRow) Grid.col(a[i]) == Grid.col(b[j]) else Grid.row(a[i]) == Grid.row(b[j])
                    if (!aligned) continue
                    val roof = listOf(a[1 - i], b[1 - j])
                    val foot = listOf(a[i], b[j])
                    val e = seenByAll(roof, d, roof + foot)
                    if (e.isNotEmpty()) {
                        return Step(SKYSCRAPER, roof + foot, listOf(d), listOf(u1, u2), eliminations = e)
                    }
                }
            }
        }
        return null
    }

    private fun xyWing(): Step? {
        val pairs = twoCandidateCells()
        for (p in pairs) {
            val near = pairs.filter { Grid.sees(it, p) && (cand[it] and cand[p]).countOneBits() == 1 }
            for ((a, b) in combinations(near, 2)) {
                val z = cand[a] and cand[b] and cand[p].inv()
                if (z.countOneBits() != 1 || cand[a] and cand[p] == cand[b] and cand[p]) continue
                val d = Grid.lowestDigit(z)
                val e = seenByAll(listOf(a, b), d, listOf(a, b, p))
                if (e.isNotEmpty()) return Step(XY_WING, listOf(p, a, b), listOf(d), eliminations = e)
            }
        }
        return null
    }

    private fun coloring(): Step? {
        for (d in 1..9) {
            val links = Array(81) { mutableSetOf<Int>() }
            for (u in Grid.units.indices) {
                val s = spots(u, d)
                if (s.size == 2) {
                    links[s[0]] += s[1]
                    links[s[1]] += s[0]
                }
            }
            val color = IntArray(81)
            for (start in Grid.CELLS) {
                if (links[start].isEmpty() || color[start] != 0) continue
                val members = mutableListOf(start)
                color[start] = 1
                var i = 0
                while (i < members.size) {
                    val c = members[i++]
                    for (n in links[c]) if (color[n] == 0) {
                        color[n] = -color[c]
                        members += n
                    }
                }
                val a = members.filter { color[it] == 1 }.sorted()
                val b = members.filter { color[it] == -1 }.sorted()
                // Two cells of one colour see each other: that whole colour is false.
                for ((bad, good) in listOf(a to b, b to a)) {
                    if (combinations(bad, 2).any { (x, y) -> Grid.sees(x, y) }) {
                        return Step(COLORING, good, listOf(d), otherCells = bad, eliminations = removals(bad, d))
                    }
                }
                val e = removals(
                    Grid.CELLS.filter { c -> c !in members && a.any { Grid.sees(it, c) } && b.any { Grid.sees(it, c) } }, d,
                )
                if (e.isNotEmpty()) return Step(COLORING, a, listOf(d), otherCells = b, eliminations = e)
            }
        }
        return null
    }

    /** Shortest chain first, so that explanations stay as short as they can be. */
    private fun xyChain(): Step? {
        val pairs = twoCandidateCells()
        var frontier = pairs.flatMap { c -> Grid.digits(cand[c]).map { Chain(listOf(c), it, otherDigit(c, it)) } }
        val seen = HashSet<Int>()
        repeat(MAX_CHAIN_LINKS) {
            val nextFrontier = mutableListOf<Chain>()
            for (chain in frontier) {
                val end = chain.cells.last()
                for (n in pairs) {
                    if (n in chain.cells || !Grid.sees(end, n) || !has(n, chain.out)) continue
                    val out = otherDigit(n, chain.out)
                    val key = ((chain.cells[0] * 9 + chain.start - 1) * 81 + n) * 9 + out - 1
                    if (!seen.add(key)) continue
                    val longer = Chain(chain.cells + n, chain.start, out)
                    if (out == chain.start && longer.cells.size >= 3) {
                        val e = seenByAll(listOf(longer.cells.first(), n), out, longer.cells)
                        if (e.isNotEmpty()) return Step(XY_CHAIN, longer.cells, listOf(out), eliminations = e)
                    }
                    nextFrontier += longer
                }
            }
            frontier = nextFrontier
        }
        return null
    }

    private fun twoCandidateCells() = Grid.CELLS.filter { cand[it].countOneBits() == 2 }

    /** The candidate left in a cell with two, once [digit] is gone. */
    private fun otherDigit(cell: Int, digit: Int) = Grid.lowestDigit(cand[cell] and bit(digit).inv())

    /** If the first of [cells] is not [start], the last one must be [out]. */
    private class Chain(val cells: List<Int>, val start: Int, val out: Int)

    companion object {
        private const val MAX_CHAIN_LINKS = 9

        /** Rows and columns. */
        private val LINES = Grid.ROWS.first..Grid.COLUMNS.last

        fun <T> combinations(items: List<T>, n: Int): List<List<T>> = when {
            n == 0 -> listOf(emptyList())
            items.size < n -> emptyList()
            else -> items.indices.flatMap { i ->
                combinations(items.subList(i + 1, items.size), n - 1).map { listOf(items[i]) + it }
            }
        }
    }
}
