package no.storm.sudoku.engine

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class EngineTest {
    @Test
    fun `every bundled puzzle has one solution and the promised difficulty`() {
        for (level in Level.entries) {
            assertTrue(PuzzleBank.size(level) >= 200, "$level")
            assertEquals(PuzzleBank.size(level), PuzzleBank.raw(level).toSet().size)
            for (p in PuzzleBank.raw(level)) {
                val g = Grid.parse(p)
                assertEquals(1, BruteForce.count(g), p)
                assertEquals(level, Generator.rate(g)?.hardest?.level, p)
            }
        }
    }

    @Test
    fun `no deduction ever contradicts the solution`() {
        val seen = mutableSetOf<Technique>()
        for (level in Level.entries) for (p in PuzzleBank.raw(level)) {
            val solution = BruteForce.solve(Grid.parse(p))!!
            val solver = Solver(Grid.parse(p))
            while (!solver.isSolved) {
                val s = solver.next()!!
                seen += s.technique
                if (s.isPlacement) assertEquals(solution[s.placeCell], s.placeDigit, "$s in $p")
                for (e in s.eliminations) assertTrue(solution[e.cell] != e.digit, "$s in $p")
                solver.apply(s)
            }
        }
        assertEquals(Technique.entries.toSet(), seen)
    }

    @Test
    fun `shuffling keeps uniqueness and difficulty`() {
        val random = Random(4)
        for (level in Level.entries) repeat(40) {
            val g = PuzzleBank.pick(level, random)
            assertEquals(1, BruteForce.count(g))
            assertEquals(level, Generator.rate(g)?.hardest?.level)
        }
    }

    @Test
    fun `every technique has lessons that show it`() {
        for (t in Technique.entries) {
            val lessons = assertNotNull(PuzzleBank.lessons[t], "$t")
            assertTrue(lessons.size >= 2, "$t")
            lessons.forEach { l ->
                assertEquals(t, l.step.technique)
                val solution = BruteForce.solve(l.values)!!
                assertTrue(l.steps.isNotEmpty())
                for (s in l.steps) {
                    if (s.isPlacement) assertEquals(solution[s.placeCell], s.placeDigit)
                    s.eliminations.forEach { assertTrue(solution[it.cell] != it.digit) }
                }
            }
        }
    }

    @Test
    fun `daily board is stable and follows the weekday`() {
        assertTrue(PuzzleBank.daily(20_000).second.contentEquals(PuzzleBank.daily(20_000).second))
        assertFalse(PuzzleBank.daily(20_000).second.contentEquals(PuzzleBank.daily(20_007).second))
        val monday = java.time.LocalDate.of(2027, 1, 4).toEpochDay()
        assertEquals(Level.EASY, PuzzleBank.dailyLevel(monday))
        assertEquals(Level.EXTREME, PuzzleBank.dailyLevel(monday - 1))
    }

    private fun game(level: Level = Level.EASY) = Game.new("g", level, PuzzleBank.pick(level, Random(1)))
    private fun Game.open() = (0..80).first { values[it] == 0 }
    private fun Game.wrongDigit(cell: Int) = (1..9).first { it != solution[cell] && it != values[cell] }

    @Test
    fun `fourth mistake stops play until the player chooses`() {
        var g = game()
        val c = g.open()
        repeat(4) {
            assertFalse(g.limitReached)
            g = g.enter(c, g.wrongDigit(c))
        }
        assertEquals(4, g.mistakes)
        assertTrue(g.limitReached)
        assertEquals(g, g.enter(c, g.solution[c]))
        val on = g.continuePastLimit()
        assertFalse(on.limitReached)
        assertTrue(on.enter(c, g.solution[c]).isLocked(c))
        val again = g.restart()
        assertEquals(0, again.mistakes)
        assertEquals(g.givens, again.values)
    }

    @Test
    fun `undo restores digits and notes but not mistakes`() {
        val g = game()
        val c = g.open()
        val noted = g.toggleNote(c, g.solution[c])
        val wrong = noted.enter(c, g.wrongDigit(c))
        assertEquals(noted.values, wrong.undo().values)
        assertEquals(noted.notes, wrong.undo().notes)
        assertEquals(1, wrong.undo().mistakes)
        assertEquals(g.notes, wrong.undo().undo().notes)
        assertEquals(g, g.undo())
    }

    @Test
    fun `correct digits are locked and tidy the notes around them`() {
        val g = game()
        val (c, peer) = g.sharedNote()
        val d = g.solution[c]
        val placed = g.toggleNote(peer, d).enter(c, d)
        assertEquals(0, placed.notes[peer])
        assertEquals(placed, placed.erase(c))
        assertEquals(placed, placed.enter(c, g.wrongDigit(c)))
        assertTrue(g.toggleNote(peer, d).enter(c, d, tidyNotes = false).notes[peer] != 0)
    }

    @Test
    fun `explained steps alone finish the hardest boards`() {
        repeat(20) { n ->
            var g = Game.new("g", Level.EXTREME, PuzzleBank.pick(Level.EXTREME, Random(n)))
            var steps = 0
            while (!g.isSolved) {
                g = g.carryOut(g.nextStep()!!)
                assertTrue(++steps < 400)
            }
        }
    }

    @Test
    fun `the proof of a step closes every other cell`() {
        for (level in Level.entries) repeat(6) { n ->
            var g = Game.new("g", level, PuzzleBank.pick(level, Random(n)))
            while (!g.isSolved) {
                val s = g.nextStep()!!
                val p = g.proof(s)
                assertTrue(p.blockers.all { g.values[it] != 0 })
                assertTrue(p.closed.all { g.values[it] == 0 && it !in s.cells })
                if (s.technique == Technique.HIDDEN_SINGLE) {
                    val open = Grid.units[s.units[0]].filter { g.values[it] == 0 }.toSet()
                    assertEquals(open - s.placeCell, p.closed)
                    if (p.complete) assertTrue(p.closed.all { c -> p.blockers.any { Grid.sees(it, c) } })
                    assertTrue(p.blockers.all { g.values[it] == s.placeDigit })
                }
                if (s.technique == Technique.NAKED_SINGLE && p.complete) {
                    assertEquals((1..9).toSet() - s.placeDigit, p.blockers.map { g.values[it] }.toSet())
                }
                if (s.isPlacement) assertEquals(s.placeDigit, g.singleAt(s.placeCell)!!.placeDigit)
                for (c in 0..80) g.singleAt(c)?.let { assertEquals(g.solution[c], it.placeDigit) }
                g = g.carryOut(s)
            }
        }
    }

    @Test
    fun `showing a number leaves the board alone and counts as help`() {
        val g = game()
        val c = g.revealTarget(null)!!
        val shown = g.logTip(EventKind.REVEAL, c)
        assertEquals(g.values, shown.values)
        val r = Analyst.report(shown.enter(c, g.solution[c]))
        assertEquals(1, r.placements.size)
        assertTrue(r.placements[0].revealed)
        assertEquals(Scoring.MAX_SOLO - Scoring.tipCost(EventKind.REVEAL), r.soloPoints)
        // Rounds stored before 1.6 have the digit in the event itself.
        assertEquals(1, Analyst.report(g.copy(events = listOf(Event(0, EventKind.REVEAL, c, g.solution[c])))).placements.size)
    }

    @Test
    fun `tips ignore wrong digits on the board`() {
        val g = game()
        val c = g.open()
        val bad = g.enter(c, g.wrongDigit(c))
        val step = bad.nextStep()!!
        assertEquals(g.solution[step.placeCell], step.placeDigit)
        assertEquals(listOf(c), bad.problems())
        assertEquals(c, bad.revealTarget(c))
        val full = g.fillNotes()
        val roomy = (0..80).first { Integer.bitCount(full.notes[it]) > 1 }
        assertEquals(listOf(roomy), full.toggleNote(roomy, g.solution[roomy]).problems())
    }

    /** An open cell, and an open neighbour where the cell's digit is still possible as a note. */
    private fun Game.sharedNote(): Pair<Int, Int> = (0..80).filter { values[it] == 0 }.firstNotNullOf { c ->
        Grid.peers[c].firstOrNull { values[it] == 0 && noteBlockers(it, solution[c]).isEmpty() }?.let { c to it }
    }

    @Test
    fun `notes that clash with a solved digit are refused`() {
        val g = game()
        val c = g.open()
        for (d in 1..9) {
            val clash = Grid.peers[c].any { g.values[it] == d }
            assertEquals(clash, g.noteBlockers(c, d).isNotEmpty())
            assertEquals(if (clash) 0 else Grid.bit(d), g.toggleNote(c, d).notes[c])
        }
        // An outdated note can still be removed.
        val (solved, peer) = g.sharedNote()
        val d = g.solution[solved]
        val stale = g.toggleNote(peer, d).enter(solved, d, tidyNotes = false)
        assertTrue(stale.notes[peer] != 0)
        assertEquals(0, stale.toggleNote(peer, d).notes[peer])
        // A wrong digit has solved nothing, so it blocks nothing.
        val wrong = g.enter(c, g.wrongDigit(c))
        assertTrue(Grid.peers[c].none { c in wrong.noteBlockers(it, wrong.values[c]) })
    }

    @Test
    fun `automatic notes are complete and can be undone`() {
        for (level in Level.entries) {
            val g = game(level)
            val full = g.fillNotes()
            assertEquals(Grid.candidates(g.values.toIntArray()).toList(), full.notes)
            assertTrue(full.problems().isEmpty())
            assertEquals(full, full.fillNotes())
            assertEquals(g.notes, full.undo().notes)
            assertEquals(0, full.events.size)
        }
        var g = game(Level.EXPERT)
        while (g.nextStep()!!.isPlacement) g = g.carryOut(g.nextStep()!!)
        val out = g.nextStep()!!
        val e = out.eliminations.first()
        assertEquals(0, g.carryOut(out).fillNotes().notes[e.cell] and Grid.bit(e.digit))
    }

    private fun play(level: Level, millis: (Step) -> Long): Game {
        var g = game(level)
        while (!g.isSolved) {
            val s = g.nextStep()!!
            g = g.copy(elapsed = g.elapsed + millis(s)).carryOut(s)
        }
        return g
    }

    @Test
    fun `report finds the slow spot and the technique behind it`() {
        val g = play(Level.EXPERT) { if (it.technique.level == Level.EXPERT) 180_000 else 2_000 }
        val r = Analyst.report(g)
        assertEquals(g.givens.count { it == 0 }, r.placements.size)
        assertEquals(g.elapsed, r.placements.sumOf { it.think })
        assertEquals(Level.EXPERT, r.stuck.first().technique!!.level)
        assertEquals(Level.EXPERT, r.practice!!.level)
        assertEquals(r.score, Analyst.summary(g, 0).score)
    }

    @Test
    fun `fast clean round gets top marks and tips cost points`() {
        val g = play(Level.EASY) { 2_000 }
        val r = Analyst.report(g)
        assertEquals(100, r.score)
        assertEquals(Grade.A, r.grade)
        assertEquals(null, r.practice)
        val helped = g.copy(events = g.events + Event(g.elapsed, EventKind.EXPLAIN))
        assertEquals(95, Analyst.report(helped).score)
    }

    private fun summary(level: Level, score: Int, at: Long, day: Long? = null) =
        Summary("$at", level, at, 0, 0, 0, score, day)

    @Test
    fun `coach moves one level at a time`() {
        assertEquals(Level.EASY, Coach.suggest(emptyList()))
        assertEquals(Level.EASY, Coach.suggest(listOf(summary(Level.EASY, 95, 1))))
        assertEquals(Level.MEDIUM, Coach.suggest(List(3) { summary(Level.EASY, 90, it.toLong()) }))
        assertEquals(Level.HARD, Coach.suggest(List(3) { summary(Level.EXPERT, 30, it.toLong()) }))
        assertEquals(Level.EXTREME, Coach.suggest(List(3) { summary(Level.EXTREME, 99, it.toLong()) }))
    }

    @Test
    fun `streak survives until the day is over`() {
        val h = listOf(7L, 8L, 9L, 5L).map { summary(Level.EASY, 80, it, it) }
        assertEquals(3, Coach.streak(h, 9))
        assertEquals(3, Coach.streak(h, 10))
        assertEquals(0, Coach.streak(h, 11))
    }
}
