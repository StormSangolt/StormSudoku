package no.storm.sudoku

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import no.storm.sudoku.engine.Analyst
import no.storm.sudoku.engine.EventKind
import no.storm.sudoku.engine.Game
import no.storm.sudoku.engine.Grid
import no.storm.sudoku.engine.Level
import no.storm.sudoku.engine.Solver
import no.storm.sudoku.engine.PuzzleBank
import no.storm.sudoku.engine.Summary
import no.storm.sudoku.engine.Technique
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.random.Random

private fun shoot(node: SemanticsNodeInteraction, name: String) {
    val file = File("build/shots/$name.png").apply { parentFile!!.mkdirs() }
    file.outputStream().use {
        node.captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
    }
}

class CleanStorage : ExternalResource() {
    override fun before() {
        ApplicationProvider.getApplicationContext<Application>().filesDir.listFiles()?.forEach { it.deleteRecursively() }
    }
}

/** Plays the real app on a simulated phone. Screenshots end up in app/build/shots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "nb-w393dp-h851dp-420dpi")
class AppTest {
    private val ui = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(CleanStorage()).around(ui)

    private val model get() = ViewModelProvider(ui.activity)[AppModel::class.java]
    private fun text(id: Int, vararg args: Any) = ui.activity.getString(id, *args)
    private fun tap(id: Int, vararg args: Any) = ui.onNodeWithText(text(id, *args)).performClick()

    private fun shot(name: String) {
        ui.waitForIdle()
        shoot(ui.onRoot(), name)
    }

    private fun cell(c: Int) =
        ui.onNode(hasContentDescription(text(R.string.cell_name, c / 9 + 1, c % 9 + 1) + ":", substring = true))

    private fun choose(c: Int) = cell(c).performSemanticsAction(SemanticsActions.OnClick)

    private fun digit(d: Int) =
        ui.onNode(hasContentDescription("$d, ", substring = true) and hasContentDescription("igjen", substring = true)).performClick()

    private fun game(slot: String = Level.EASY.name) = model.boards.getValue(slot)
    private fun Game.open() = (0..80).first { values[it] == 0 }
    private fun Game.wrongFor(c: Int) = (1..9).first { it != solution[c] && it != values[c] }

    @Test
    fun `a round from first tap to analysis`() {
        shot("home")
        ui.onAllNodesWithText(text(R.string.play))[0].performClick()
        val first = game().open()
        choose(first)
        digit(game().solution[first])
        assertTrue(game().isLocked(first))
        val second = game().open()
        choose(second)
        digit(game().wrongFor(second))
        assertEquals(1, game().mistakes)
        shot("play")
        while (!game().isSolved) {
            val c = (0..80).first { !game().isLocked(it) }
            choose(c)
            digit(game().solution[c])
        }
        ui.waitUntil(10_000) { model.screen is Screen.Result }
        ui.waitUntil(10_000) { ui.onAllNodesWithText(text(R.string.replay)).fetchSemanticsNodes().isNotEmpty() }
        val history = model.history.single()
        assertEquals(1, history.mistakes)
        shot("result")
        tap(R.string.home)
        assertEquals(Screen.Home, model.screen)
        assertTrue("a new board is waiting", game().events.isEmpty())
        assertNotEquals(history.id, game().id)
    }

    @Test
    fun `four mistakes give the choice to finish or start over`() {
        ui.runOnIdle { model.play(Level.HARD.name) }
        val slot = Level.HARD.name
        val c = game(slot).open()
        fun fail() = repeat(4) {
            choose(c)
            digit(game(slot).wrongFor(c))
        }
        fail()
        ui.onNodeWithText(text(R.string.limit_title)).assertExists()
        shot("limit")
        tap(R.string.limit_restart)
        assertEquals(0, game(slot).mistakes)
        assertEquals(game(slot).givens, game(slot).values)
        fail()
        tap(R.string.limit_continue)
        choose(c)
        digit(game(slot).solution[c])
        assertTrue(game(slot).isLocked(c))
        assertEquals(4, game(slot).mistakes)
    }

    @Test
    fun `all four tips work`() {
        ui.runOnIdle { model.play(Level.EXPERT.name) }
        val slot = Level.EXPERT.name
        tap(R.string.tips)
        shot("tips")
        tap(R.string.tip_nudge)
        shot("nudge")
        tap(R.string.close)
        repeat(60) {
            val step = game(slot).nextStep() ?: return@repeat
            if (!step.technique.isSingle) return@repeat
            ui.runOnIdle { model.change(slot) { it.carryOut(step) } }
        }
        tap(R.string.tips)
        tap(R.string.tip_explain)
        shot("explain_1")
        tap(R.string.g_next)
        shot("explain_2")
        tap(R.string.g_next)
        shot("explain_3")
        tap(R.string.strike_out)
        assertTrue(game(slot).ruledOut.any { it != 0 })

        // Showing a number leaves the entering to the player, and reading it twice costs once.
        val before = game(slot)
        repeat(2) {
            tap(R.string.tips)
            tap(R.string.tip_reveal)
            assertEquals(before.values, game(slot).values)
            assertEquals(before.events.size + 1, game(slot).events.size)
            if (it == 0) tap(R.string.close)
        }
        shot("reveal")
        val shown = model.panel as Panel.Reveal
        tap(R.string.enter_yourself)
        digit(shown.digit)
        assertTrue(game(slot).isLocked(shown.cell))
        tap(R.string.tips)
        tap(R.string.tip_check)
        ui.onNodeWithText(text(R.string.check_clean)).assertExists()
    }

    @Test
    fun `a tip costs again after starting over`() {
        val slot = Level.EASY.name
        ui.runOnIdle {
            model.play(slot)
            repeat(2) { model.tip(slot, EventKind.NUDGE, null) }
            assertEquals(1, game(slot).tipCount)
            model.restart(slot)
            assertEquals(0, game(slot).tipCount)
            model.tip(slot, EventKind.NUDGE, null)
            assertEquals(1, game(slot).tipCount)
        }
    }

    @Test
    fun `the notes key says whether it is on`() {
        ui.runOnIdle { model.play(Level.EASY.name) }
        ui.onNodeWithText(text(R.string.notes)).assertIsOff().performClick().assertIsOn()
    }

    @Test
    fun `every technique can be explained step by step`() {
        ui.runOnIdle { model.play(Level.EASY.name) }
        for (t in Technique.entries) for (lesson in PuzzleBank.lessons.getValue(t)) {
            val values = lesson.values.toList()
            val proof = Solver(lesson.values, lesson.cand).proof(lesson.step)
            val panel = Panel.Explain(lesson.step, lesson.cand.toList(), proof)
            val pages = ui.activity.resources.guide(panel, BoardLook(values, values))
            assertEquals(3, pages.size)
            for (page in pages) {
                assertTrue("$t: ${page.text}", page.text.isNotBlank() && '%' !in page.text)
                assertTrue(page.look.flagged.all { values[it] != 0 } && page.look.closed.all { values[it] == 0 })
            }
            if (t == Technique.XY_CHAIN) {
                // The chain has to end on the digit it is about.
                assertEquals(lesson.step.digits[0], pages[1].look.ghosts.getValue(lesson.step.cells.last()))
            }
        }
    }

    @Test
    fun `an explained number is entered by the player`() {
        val slot = Level.EASY.name
        ui.runOnIdle { model.play(slot) }
        val step = game(slot).nextStep()!!
        tap(R.string.tips)
        tap(R.string.tip_explain)
        tap(R.string.g_next)
        shot("explain_single")
        tap(R.string.g_back)
        repeat(2) { tap(R.string.g_next) }
        val before = game(slot).values
        tap(R.string.enter_yourself)
        assertEquals(before, game(slot).values)
        digit(step.placeDigit)
        assertTrue(game(slot).isLocked(step.placeCell))
    }

    @Test
    fun `a held digit fills the cells that are tapped`() {
        ui.runOnIdle { model.play(Level.EASY.name) }
        val d = (1..9).first { game().remaining(it) in 3..7 }
        ui.onNode(hasContentDescription("$d, ", substring = true) and hasContentDescription("igjen", substring = true))
            .performSemanticsAction(SemanticsActions.OnLongClick)
        val cells = (0..80).filter { game().values[it] == 0 && game().solution[it] == d }.take(2)
        cells.forEach(::choose)
        assertTrue(cells.all { game().isLocked(it) })
        shot("held")
    }

    @Test
    fun `sliding from a cell enters the digit`() {
        ui.runOnIdle { model.play(Level.EASY.name) }
        val c = (36..44).first { game().values[it] == 0 }
        val d = game().solution[c]
        ui.mainClock.autoAdvance = true
        val node = ui.onNode(hasContentDescription(text(R.string.cell_name, c / 9 + 1, c % 9 + 1) + ":", substring = true))
        val bounds = node.fetchSemanticsNode().boundsInRoot
        val density = ui.activity.resources.displayMetrics.density
        val key = 58 * density
        val side = 389 * density
        val boardLeft = 2 * density
        val left = (bounds.center.x - boardLeft - key * 1.5f).coerceIn(0f, side - key * 3) + boardLeft
        val target = Offset(left + ((d - 1) % 3 + 0.5f) * key, bounds.top - key * 3.3f + ((d - 1) / 3 + 0.5f) * key)
        ui.onRoot().performTouchInput {
            down(bounds.center)
            advanceEventTime(400)
        }
        ui.mainClock.advanceTimeBy(400)
        ui.onRoot().performTouchInput { moveTo(target) }
        shot("lens")
        ui.onRoot().performTouchInput { up() }
        ui.waitForIdle()
        assertTrue(game().isLocked(c))
        assertEquals(d, game().values[c])
    }

    @Test
    fun `every level has its own weather`() {
        for (level in Level.entries) {
            ui.onNode(hasContentDescription(text(level.title))).performClick()
            ui.waitForIdle()
            assertEquals(level, model.homeLevel)
            shot("home_${level.name.lowercase()}")
        }
    }

    @Test
    fun `a started board can be swapped and brought back`() {
        val c = game().open()
        ui.runOnIdle { model.play(Level.EASY.name) }
        choose(c)
        digit(game().solution[c])
        val old = game()
        ui.runOnIdle { model.back() }
        ui.waitForIdle()
        shot("home_started")
        tap(R.string.new_board)
        assertNotEquals(old.id, game().id)
        tap(R.string.bring_back)
        assertEquals(old.id, game().id)
        assertTrue(game().isLocked(c))
        tap(R.string.new_board)
        ui.runOnIdle { model.play(Level.EASY.name) }
        val first = game().open()
        choose(first)
        digit(game().solution[first])
        assertTrue(!model.canBringBack(Level.EASY))
        assertTrue(model.history.isEmpty())
    }

    private fun assertBoardIsSquare() {
        val name = text(R.string.play) + ", " + text(R.string.level_easy)
        val size = ui.onNode(hasContentDescription(name)).fetchSemanticsNode().size
        assertEquals(size.width.toFloat(), size.height.toFloat(), 2f)
    }

    @Test
    fun `barbs grow under the finger and less for each neighbour`() {
        assertEquals(1f, swell(0f), 0.001f)
        assertTrue(swell(1f) in 0.1f..0.6f)
        assertEquals(swell(1f), swell(-1f), 0.001f)
        assertEquals(0f, swell(2f), 0.001f)
    }

    private fun slideScale(from: Level, to: Level, check: () -> Unit) {
        fun at(l: Level) = ui.onNode(hasContentDescription(text(l.title))).fetchSemanticsNode().boundsInRoot.center
        val start = at(from)
        val end = at(to)
        ui.onRoot().performTouchInput {
            down(start)
            advanceEventTime(600)
            for (i in 1..12) moveTo(start + (end - start) * (i / 12f), 16)
        }
        ui.mainClock.advanceTimeBy(600)
        check()
        shot("slide_${from.name.lowercase()}_${to.name.lowercase()}")
        ui.onRoot().performTouchInput { up() }
        ui.waitForIdle()
        check()
    }

    @Test
    fun `holding a level and sliding moves through the others`() {
        slideScale(Level.EASY, Level.EXPERT) { assertEquals(Level.EXPERT, model.homeLevel) }
        slideScale(Level.EXPERT, Level.MEDIUM) { assertEquals(Level.MEDIUM, model.homeLevel) }
        assertEquals(Screen.Home, model.screen)
        ui.runOnIdle { model.goTo(Screen.Stats) }
        ui.waitForIdle()
        slideScale(Level.EASY, Level.EXTREME) { assertEquals(Level.EXTREME, model.statsLevel) }
    }

    @Test
    fun `the menu switches pages directly and back leads home`() {
        tap(R.string.school)
        assertEquals(Screen.School, model.screen)
        ui.onNodeWithText(text(R.string.t_xy_chain)).performScrollTo()
        ui.onNode(hasText(text(R.string.options)) and isSelectable()).performClick()
        assertEquals(Screen.Options, model.screen)
        ui.onNode(hasText(text(R.string.stats)) and isSelectable()).performClick()
        assertEquals(Screen.Stats, model.screen)
        ui.onNode(hasText(text(R.string.school)) and isSelectable()).performClick()
        ui.onNodeWithText(text(R.string.t_xy_chain)).assertIsDisplayed()
        ui.runOnIdle { ui.activity.onBackPressedDispatcher.onBackPressed() }
        ui.waitForIdle()
        assertEquals(Screen.Home, model.screen)
    }

    @Test
    fun `notes, erase, undo and pause`() {
        ui.runOnIdle { model.play(Level.MEDIUM.name) }
        val slot = Level.MEDIUM.name
        val full = game(slot).fillNotes().notes
        val c = (0..80).first { Integer.bitCount(full[it]) in 2..8 }
        val (one, two) = Grid.digits(full[c])
        val both = Grid.bit(one) or Grid.bit(two)
        val blocked = (1..9).first { game(slot).noteBlockers(c, it).isNotEmpty() && game(slot).remaining(it) > 0 }
        choose(c)
        tap(R.string.notes)
        digit(one)
        digit(two)
        digit(blocked)
        shot("note_blocked")
        assertEquals(both, game(slot).notes[c])
        assertEquals(0, game(slot).mistakes)
        ui.onNode(hasContentDescription(text(R.string.erase))).performClick()
        assertEquals(0, game(slot).notes[c])
        tap(R.string.undo)
        assertEquals(both, game(slot).notes[c])
        ui.onNodeWithText(time(model.clock)).performClick()
        ui.onNodeWithText(text(R.string.resume)).assertExists()
        shot("paused")
        tap(R.string.resume)
        ui.runOnIdle { model.back() }
        ui.waitForIdle()
        assertEquals(both, game(slot).notes[c])
        ui.runOnIdle { model.play(slot) }
        assertEquals(both, game(slot).notes[c])
        tap(R.string.auto_notes)
        assertEquals(full, game(slot).notes)
        ui.mainClock.advanceTimeBy(1500)
        shot("auto_notes")
        tap(R.string.undo)
        assertEquals(both, game(slot).notes[c])
    }

    @Test
    fun `lesson accepts the right cell`() {
        tap(R.string.school)
        shot("school")
        ui.onNodeWithText(text(R.string.t_x_wing)).performScrollTo().performClick()
        shot("lesson")
        ui.onNodeWithText(text(R.string.lesson_try)).performScrollTo().performClick()
        val lesson = PuzzleBank.lessons.getValue(Technique.X_WING)[1]
        val miss = (0..80).first { lesson.values[it] == 0 && lesson.answer(it) == null }
        choose(miss)
        ui.onNodeWithText(text(R.string.lesson_wrong)).assertExists()
        choose(lesson.step.eliminations[0].cell)
        assertTrue(Technique.X_WING in model.settings.lessonsDone)
        shot("lesson_done")
    }

    @Test
    fun `every technique opens and explains itself`() {
        for (t in Technique.entries) {
            ui.runOnIdle { model.open(Screen.Learn(t)) }
            ui.onNodeWithText(text(R.string.lesson_try)).assertExists()
            ui.runOnIdle { model.back() }
        }
    }

    @Test
    @Config(qualifiers = "nb-w393dp-h851dp-night-420dpi")
    fun `dark theme`() {
        shot("dark_home")
        ui.runOnIdle { model.play(Level.EXTREME.name) }
        choose(game(Level.EXTREME.name).open())
        shot("dark_play")
        ui.runOnIdle { model.back() }
        tap(R.string.options)
        shot("dark_options")
    }

    @Test
    @Config(qualifiers = "en-w320dp-h568dp-320dpi")
    fun `small phone in English`() {
        assertBoardIsSquare()
        shot("small_home")
        ui.runOnIdle { model.play(Level.EXPERT.name) }
        shot("small_play")
        tap(R.string.tips)
        shot("small_tips")
    }

    @Test
    @Config(qualifiers = "nb-w851dp-h393dp-land-420dpi")
    fun `landscape`() {
        assertBoardIsSquare()
        shot("land_home")
        ui.runOnIdle { model.play(Level.HARD.name) }
        shot("land_play")
    }
}

/** Starts the app on top of files from earlier rounds. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "nb-w393dp-h851dp-420dpi")
class HistoryTest {
    private val ui = createEmptyComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(CleanStorage()).around(ui)

    private fun Game.open() = (0..80).first { values[it] == 0 }

    private fun round(n: Int, random: Random): Game {
        var g = Game.new("h$n", Level.EXPERT, PuzzleBank.pick(Level.EXPERT, random))
        while (!g.isSolved) {
            val s = g.nextStep()!!
            if (random.nextInt(70) == 0) {
                val c = g.open()
                g = g.enter(c, (1..9).first { it != g.solution[c] })
            }
            if (s.technique > Technique.HIDDEN_PAIR && n % 2 == 1) g = g.logTip(EventKind.EXPLAIN)
            val pause = if (s.isPlacement) (2_000L + random.nextInt(9_000)) * (20 - n) / 10 else 40_000L
            g = g.copy(elapsed = g.elapsed + pause).carryOut(s)
        }
        return g
    }

    @Test
    fun `statistics and stored analysis survive a restart`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val store = Store(app)
        val random = Random(3)
        val games = (0 until 14).map { round(it, random) }
        games.forEach(store::saveFinished)
        store.save(games.mapIndexed { n, g -> Analyst.summary(g, 1_798_000_000_000 + n * 86_400_000L) })
        val deadline = System.currentTimeMillis() + 10_000
        while (Store(app).history().size < 14 && System.currentTimeMillis() < deadline) Thread.sleep(20)

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var activity: MainActivity
            scenario.onActivity { activity = it }
            val model = ViewModelProvider(activity)[AppModel::class.java]
            assertEquals(14, model.history.size)
            shoot(ui.onRoot(), "home_history")
            ui.runOnIdle { model.goTo(Screen.Stats) }
            ui.onNodeWithText(activity.getString(R.string.all_rounds)).assertExists()
            shoot(ui.onRoot(), "stats")

            val level = model.statsLevel
            fun swipe(on: SemanticsNodeInteraction, by: Float) {
                val y = on.fetchSemanticsNode().boundsInRoot.center.y
                ui.onRoot().performTouchInput { swipe(Offset(centerX - by / 2, y), Offset(centerX + by / 2, y), 200) }
                ui.waitForIdle()
            }
            val chart = ui.onNode(hasContentDescription(activity.getString(R.string.c_points) + ":", substring = true))
            swipe(chart, -400f)
            assertEquals("a drag on a chart reads the chart", level, model.statsLevel)
            val figures = ui.onNodeWithText(activity.getString(R.string.s_rounds))
            swipe(figures, -40f)
            assertEquals("a short pull springs back", level, model.statsLevel)
            swipe(figures, 400f)
            assertEquals(Level.entries[level.ordinal - 1], model.statsLevel)
            swipe(ui.onRoot(), -400f)
            assertEquals(level, model.statsLevel)
            assertEquals(Screen.Stats, model.screen)

            ui.runOnIdle { model.open(Screen.Result("h13", true)) }
            val heading = activity.getString(R.string.techniques_used)
            ui.waitUntil(10_000) { ui.onAllNodesWithText(heading).fetchSemanticsNodes().isNotEmpty() }
            shoot(ui.onRoot(), "analysis")
            ui.onNodeWithText(heading).performScrollTo()
            shoot(ui.onRoot(), "analysis_lower")
        }
    }
}

@RunWith(RobolectricTestRunner::class)
class LocaleTest {
    @Test
    @Config(qualifiers = "nn")
    fun `nynorsk phones get the Norwegian texts`() {
        val activity = org.robolectric.Robolectric.buildActivity(MainActivity::class.java).setup().get()
        assertEquals("Lett", activity.getString(R.string.level_easy))
    }
}
