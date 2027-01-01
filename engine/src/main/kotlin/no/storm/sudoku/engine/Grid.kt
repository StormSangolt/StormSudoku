package no.storm.sudoku.engine

/**
 * Cells are numbered 0..80, row by row. A unit is a row, a column or a box, numbered 0..26 in that order.
 * A set of digits is a bit mask, with digit 1 in the lowest bit.
 */
object Grid {
    /** Every digit from 1 to 9. */
    const val ALL = 0x1FF

    val CELLS = 0..80
    val ROWS = 0..8
    val COLUMNS = 9..17
    val BOXES = 18..26

    fun row(cell: Int) = cell / 9
    fun col(cell: Int) = cell % 9
    fun box(cell: Int) = cell / 27 * 3 + cell % 9 / 3

    fun rowUnit(cell: Int) = ROWS.first + row(cell)
    fun columnUnit(cell: Int) = COLUMNS.first + col(cell)
    fun boxUnit(cell: Int) = BOXES.first + box(cell)

    val units: Array<IntArray> = Array(27) { u ->
        when (u) {
            in ROWS -> IntArray(9) { u * 9 + it }
            in COLUMNS -> IntArray(9) { it * 9 + (u - COLUMNS.first) }
            else -> {
                val b = u - BOXES.first
                IntArray(9) { (b / 3 * 3 + it / 3) * 9 + b % 3 * 3 + it % 3 }
            }
        }
    }

    val unitsOf: Array<IntArray> = Array(81) { intArrayOf(rowUnit(it), columnUnit(it), boxUnit(it)) }

    val peers: Array<IntArray> = Array(81) { c ->
        (cellsIn(unitsOf[c].asIterable()) - c).sorted().toIntArray()
    }

    private val sees = Array(81) { c -> BooleanArray(81).also { a -> peers[c].forEach { p -> a[p] = true } } }

    fun sees(a: Int, b: Int) = sees[a][b]

    fun bit(digit: Int) = 1 shl (digit - 1)

    fun digits(mask: Int): List<Int> = (1..9).filter { mask and bit(it) != 0 }

    fun lowestDigit(mask: Int) = mask.countTrailingZeroBits() + 1

    /** Every cell that lies in one of [units]. */
    fun cellsIn(units: Iterable<Int>): Set<Int> = units.flatMapTo(mutableSetOf()) { this.units[it].asIterable() }

    /** Candidate masks implied by the placed digits alone. Filled cells get 0. */
    fun candidates(values: IntArray): IntArray = IntArray(81) { c ->
        if (values[c] != 0) 0
        else {
            var mask = ALL
            for (p in peers[c]) if (values[p] != 0) mask = mask and bit(values[p]).inv()
            mask
        }
    }

    fun parse(text: String): IntArray {
        require(text.length == 81) { "Expected 81 characters, got ${text.length}" }
        return IntArray(81) { if (text[it] in '1'..'9') text[it] - '0' else 0 }
    }

    fun format(values: IntArray): String = values.joinToString("") { if (it == 0) "." else it.toString() }
}
