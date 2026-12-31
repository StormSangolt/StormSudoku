package no.storm.sudoku.engine

import kotlinx.serialization.Serializable

enum class Grade { A, B, C, D, E, F }

enum class Fluency { FLUENT, SLOW, HELPED }

/** One solved cell. [technique] is the hardest one needed to get there, or null for a guess. */
data class Placement(
    val t: Long,
    val cell: Int,
    val digit: Int,
    val think: Long,
    val technique: Technique?,
    val mistakes: Int,
    val tips: List<EventKind>,
    val revealed: Boolean,
)

data class TechniqueResult(val technique: Technique, val times: Int, val fluency: Fluency)

data class Report(
    val score: Int,
    val timePoints: Int,
    val accuracyPoints: Int,
    val soloPoints: Int,
    val placements: List<Placement>,
    val stuck: List<Placement>,
    val techniques: List<TechniqueResult>,
    val practice: Technique?,
) {
    val grade get() = Scoring.grade(score)
}

/** What the history list and the charts need from a finished round. */
@Serializable
data class Summary(
    val id: String,
    val level: Level,
    val finishedAt: Long,
    val elapsed: Long,
    val mistakes: Int,
    val tips: Int,
    val score: Int,
    val dailyDay: Long? = null,
)

object Scoring {
    const val MAX_TIME = 40
    const val MAX_ACCURACY = 40
    const val MAX_SOLO = 20

    fun parTime(level: Level): Long = 60_000L * when (level) {
        Level.EASY -> 6
        Level.MEDIUM -> 11
        Level.HARD -> 18
        Level.EXPERT -> 28
        Level.EXTREME -> 40
    }

    /** Full marks up to 60 % of par, nothing from three times par. */
    fun timePoints(level: Level, elapsed: Long): Int {
        val ratio = elapsed.toDouble() / parTime(level)
        return (MAX_TIME * ((3 - ratio) / 2.4)).toInt().coerceIn(0, MAX_TIME)
    }

    fun accuracyPoints(mistakes: Int) = (MAX_ACCURACY - 8 * mistakes).coerceAtLeast(0)

    fun tipCost(kind: EventKind) = when (kind) {
        EventKind.NUDGE -> 2
        EventKind.CHECK -> 3
        EventKind.EXPLAIN -> 5
        EventKind.REVEAL -> 8
        else -> 0
    }

    fun soloPoints(events: List<Event>) = (MAX_SOLO - events.sumOf { tipCost(it.kind) }).coerceAtLeast(0)

    fun grade(score: Int) = when {
        score >= 90 -> Grade.A
        score >= 77 -> Grade.B
        score >= 62 -> Grade.C
        score >= 47 -> Grade.D
        score >= 32 -> Grade.E
        else -> Grade.F
    }
}

object Analyst {
    private const val STUCK_FLOOR = 20_000L

    fun summary(game: Game, finishedAt: Long) = Summary(
        game.id, game.level, finishedAt, game.elapsed, game.mistakes,
        game.events.count { it.kind.isTip },
        Scoring.timePoints(game.level, game.elapsed) + Scoring.accuracyPoints(game.mistakes) +
            Scoring.soloPoints(game.events),
        game.dailyDay,
    )

    fun report(game: Game): Report {
        val placements = placements(game)
        val median = placements.map { it.think }.sorted().let { if (it.isEmpty()) 0 else it[it.size / 2] }
        val slow = maxOf(STUCK_FLOOR, median * 5 / 2)
        val stuck = placements.filter { it.think >= slow }.sortedByDescending { it.think }.take(3)
        val techniques = placements.filter { it.technique != null }.groupBy { it.technique!! }.map { (t, list) ->
            val helped = list.count { p -> p.tips.any { it == EventKind.EXPLAIN || it == EventKind.REVEAL } }
            val slowCount = list.count { it.think >= slow || it.mistakes > 0 }
            val fluency = when {
                helped * 3 >= list.size -> Fluency.HELPED
                slowCount * 3 >= list.size -> Fluency.SLOW
                else -> Fluency.FLUENT
            }
            TechniqueResult(t, list.size, fluency)
        }.sortedBy { it.technique }
        val time = Scoring.timePoints(game.level, game.elapsed)
        val accuracy = Scoring.accuracyPoints(game.mistakes)
        val solo = Scoring.soloPoints(game.events)
        return Report(
            time + accuracy + solo, time, accuracy, solo, placements, stuck, techniques,
            practice = techniques.filter { it.fluency != Fluency.FLUENT }
                .maxWithOrNull(compareBy({ it.fluency }, { it.technique }))?.technique,
        )
    }

    private fun placements(game: Game): List<Placement> {
        val solver = Solver(game.givens.toIntArray())
        val out = mutableListOf<Placement>()
        var last = 0L
        var mistakes = 0
        val tips = mutableListOf<EventKind>()
        for (e in game.events) {
            if (e.kind == EventKind.WRONG) mistakes++
            if (e.kind.isTip) tips += e.kind
            val solves = e.kind.setsCell && e.digit == game.solution[e.cell]
            // A digit that was undone and put back counts only the first time.
            if (!solves || solver.values[e.cell] != 0) continue
            val technique = required(solver, e.cell)
            out += Placement(
                e.t, e.cell, e.digit, e.t - last, technique, mistakes, tips.toList(), e.kind == EventKind.REVEAL,
            )
            solver.place(e.cell, e.digit)
            last = e.t
            mistakes = 0
            tips.clear()
        }
        return out
    }

    /**
     * The hardest technique needed before [cell] can be filled. Eliminations stay in [solver], so
     * each one is credited to the first placement that depended on it.
     */
    private fun required(solver: Solver, cell: Int): Technique? {
        var hardest: Technique? = null
        while (true) {
            single(solver, cell)?.let { return maxOf(it, hardest ?: it) }
            val step = Technique.entries.filter { !it.isSingle }.firstNotNullOfOrNull { solver.find(it) } ?: return null
            solver.apply(step)
            hardest = maxOf(step.technique, hardest ?: step.technique)
        }
    }

    private fun single(s: Solver, cell: Int): Technique? {
        val units = Grid.unitsOf[cell].map { Grid.units[it] }
        if (units.any { u -> u.count { s.values[it] == 0 } == 1 }) return Technique.FULL_HOUSE
        val hidden = Grid.digits(s.cand[cell]).any { d ->
            units.any { u -> u.none { it != cell && s.cand[it] and Grid.bit(d) != 0 } }
        }
        return when {
            hidden -> Technique.HIDDEN_SINGLE
            Integer.bitCount(s.cand[cell]) == 1 -> Technique.NAKED_SINGLE
            else -> null
        }
    }
}

object Coach {
    private const val WINDOW = 4

    /** The level that should feel right now, judged on the latest rounds at the level last played. */
    fun suggest(history: List<Summary>): Level {
        val latest = history.maxByOrNull { it.finishedAt } ?: return Level.EASY
        val recent = history.filter { it.level == latest.level }.sortedByDescending { it.finishedAt }.take(WINDOW)
        val average = recent.map { it.score }.average()
        val step = when {
            recent.size >= 2 && average >= 80 -> 1
            recent.size >= 2 && average < 45 -> -1
            else -> 0
        }
        return Level.entries[(latest.level.ordinal + step).coerceIn(0, Level.entries.lastIndex)]
    }

    /** Days in a row with a finished daily board, counting back from [today] or yesterday. */
    fun streak(history: List<Summary>, today: Long): Int {
        val days = history.mapNotNull { it.dailyDay }.toSet()
        var day = if (today in days) today else today - 1
        var n = 0
        while (day in days) {
            n++
            day--
        }
        return n
    }
}
