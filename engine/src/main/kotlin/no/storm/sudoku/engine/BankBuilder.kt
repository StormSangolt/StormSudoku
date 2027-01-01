package no.storm.sudoku.engine

import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.random.Random

private const val LESSONS_PER_TECHNIQUE = 4
private val ROW_FIRST = setOf(Technique.X_WING, Technique.SWORDFISH)

fun main(args: Array<String>) {
    val out = File(args[0])
    val perLevel = args[1].toInt()
    val bank = Level.entries.associateWith { level ->
        val found = ConcurrentLinkedQueue<String>()
        (0 until Runtime.getRuntime().availableProcessors()).map { n ->
            thread {
                val random = Random(level.ordinal * 1000L + n)
                while (found.size < perLevel) Generator.attempt(level, random)?.let { found += Grid.format(it) }
            }
        }.forEach { it.join() }
        println("$level: ${found.size}")
        found.distinct().take(perLevel)
    }
    File(out, "puzzles.txt").writeText(
        bank.entries.joinToString("\n", postfix = "\n") { (l, p) -> p.joinToString("\n") { "$l $it" } },
    )
    File(out, "lessons.txt").writeText(lessons(bank.values.flatten()).joinToString("\n", postfix = "\n"))
}

/** The clearest positions for each technique: few open cells, a small pattern and an obvious effect. */
private fun lessons(puzzles: List<String>): List<String> {
    val best = Technique.entries.associateWith { mutableListOf<Pair<Int, String>>() }
    for (p in puzzles) {
        val solver = Solver(Grid.parse(p))
        val used = mutableSetOf<Technique>()
        while (!solver.isSolved) {
            val step = solver.next() ?: break
            if (used.add(step.technique)) {
                val open = solver.values.count { it == 0 }
                val cost = (step.cells.size + step.otherCells.size) * 6 + abs(open - 38) +
                    (if (step.isPlacement) 0 else 8 / step.eliminations.size) +
                    // The lesson text describes fish by rows, so show those first.
                    (if (step.technique in ROW_FIRST && step.units[0] !in Grid.ROWS) 40 else 0)
                best.getValue(step.technique) += cost to
                    "${step.technique} ${Grid.format(solver.values)} ${solver.cand.joinToString(",")}"
            }
            solver.apply(step)
        }
    }
    return best.values.flatMap { list -> list.sortedBy { it.first }.take(LESSONS_PER_TECHNIQUE).map { it.second } }
}
