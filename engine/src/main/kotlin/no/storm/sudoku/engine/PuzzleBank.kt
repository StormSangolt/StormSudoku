package no.storm.sudoku.engine

import kotlin.random.Random

/** Pre-rated puzzles, so that a new board of the right difficulty is instant. */
object PuzzleBank {
    private val puzzles: Map<Level, List<String>> by lazy {
        lines("puzzles.txt").map { it.split(' ') }.groupBy({ Level.valueOf(it[0]) }, { it[1] })
    }

    val lessons: Map<Technique, List<Lesson>> by lazy {
        lines("lessons.txt").map { line ->
            val (name, values, cand) = line.split(' ')
            Lesson(
                Technique.valueOf(name),
                Grid.parse(values),
                cand.split(',').map { it.toInt() }.toIntArray(),
            )
        }.groupBy { it.technique }
    }

    fun size(level: Level) = puzzles.getValue(level).size

    fun raw(level: Level): List<String> = puzzles.getValue(level)

    fun pick(level: Level, random: Random = Random.Default): IntArray =
        Generator.shuffle(Grid.parse(puzzles.getValue(level).random(random)), random)

    /** Same board for the same day on every device. Monday is easy, the weekend is hard. */
    fun daily(epochDay: Long): Pair<Level, IntArray> {
        val level = dailyLevel(epochDay)
        return level to pick(level, Random(epochDay * 7919 + 17))
    }

    fun dailyLevel(epochDay: Long): Level = when (Math.floorMod(epochDay + 3, 7L).toInt()) {
        0 -> Level.EASY
        1, 2 -> Level.MEDIUM
        3, 4 -> Level.HARD
        5 -> Level.EXPERT
        else -> Level.EXTREME
    }

    private fun lines(name: String): List<String> =
        PuzzleBank::class.java.getResourceAsStream("/$name")!!.bufferedReader().readLines().filter { it.isNotBlank() }
}

class Lesson(val technique: Technique, val values: IntArray, val cand: IntArray) {
    val step: Step by lazy { Solver(values, cand).find(technique)!! }
}
