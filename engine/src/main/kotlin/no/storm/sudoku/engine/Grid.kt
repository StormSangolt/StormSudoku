package no.storm.sudoku.engine

/** Cells are numbered 0..80, row by row. Units are 0..8 rows, 9..17 columns, 18..26 boxes. */
object Grid {
    const val ALL = 0x1FF

    fun row(cell: Int) = cell / 9
    fun col(cell: Int) = cell % 9
    fun box(cell: Int) = cell / 27 * 3 + cell % 9 / 3

    val units: Array<IntArray> = Array(27) { u ->
        when {
            u < 9 -> IntArray(9) { u * 9 + it }
            u < 18 -> IntArray(9) { it * 9 + (u - 9) }
            else -> {
                val b = u - 18
                IntArray(9) { (b / 3 * 3 + it / 3) * 9 + b % 3 * 3 + it % 3 }
            }
        }
    }

    val unitsOf: Array<IntArray> = Array(81) { intArrayOf(row(it), 9 + col(it), 18 + box(it)) }

    val peers: Array<IntArray> = Array(81) { c ->
        unitsOf[c].flatMap { units[it].toList() }.filter { it != c }.distinct().sorted().toIntArray()
    }

    private val sees = Array(81) { c -> BooleanArray(81).also { a -> peers[c].forEach { p -> a[p] = true } } }

    fun sees(a: Int, b: Int) = sees[a][b]

    fun bit(digit: Int) = 1 shl (digit - 1)

    fun digits(mask: Int): List<Int> = (1..9).filter { mask and bit(it) != 0 }

    fun lowestDigit(mask: Int) = Integer.numberOfTrailingZeros(mask) + 1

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
