package no.storm.sudoku

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import java.time.LocalDate
import java.util.UUID
import no.storm.sudoku.engine.Analyst
import no.storm.sudoku.engine.Coach
import no.storm.sudoku.engine.EventKind
import no.storm.sudoku.engine.Game
import no.storm.sudoku.engine.Level
import no.storm.sudoku.engine.Proof
import no.storm.sudoku.engine.PuzzleBank
import no.storm.sudoku.engine.Step
import no.storm.sudoku.engine.Technique

sealed interface Screen {
    /** Place in the menu at the bottom, or -1 for screens that cover it. */
    val tab get() = TABS.indexOf(this)

    data object Home : Screen
    data class Play(val slot: String) : Screen
    data class Result(val id: String, val fresh: Boolean) : Screen
    data object School : Screen
    data class Learn(val technique: Technique) : Screen
    data object Stats : Screen
    data object Options : Screen

    companion object {
        val TABS by lazy { listOf(Home, School, Stats, Options) }
    }
}

/** What the area below the board shows. */
sealed interface Panel {
    data object Pad : Panel
    data object Tips : Panel
    data class Nudge(val step: Step) : Panel
    data class Explain(val step: Step, val candidates: List<Int>, val proof: Proof, val page: Int = 0) : Panel

    /** The number for one cell, for the player to enter. [step] says why, when it can be seen already. */
    data class Reveal(val cell: Int, val digit: Int, val step: Step?, val proof: Proof?) : Panel
    data class Check(val cells: List<Int>) : Panel
    data object Limit : Panel
    data object Paused : Panel
}

class AppModel(app: Application) : AndroidViewModel(app) {
    private val store = Store(app)
    val feedback = Feedback(app)

    val stack = mutableStateListOf<Screen>(Screen.Home)
    val screen get() = stack.last()

    /** The board being played, or null on the other screens. */
    val openSlot get() = (screen as? Screen.Play)?.slot

    var settings by mutableStateOf(store.settings())
        private set
    var history by mutableStateOf(store.history())
        private set

    /** The board waiting behind each level, started or not. Keys are level names. */
    val boards = mutableStateMapOf<String, Game>()
    var today by mutableLongStateOf(LocalDate.now().toEpochDay())
        private set

    var panel by mutableStateOf<Panel>(Panel.Pad)
    var clock by mutableLongStateOf(0L)
        private set

    /** The level in view on the home screen; it also sets the tone of the other pages. */
    var homeLevel by mutableStateOf(Coach.suggest(history))

    /** Where the front page is between levels, 0..4, while it is being swiped. */
    var homePosition by mutableFloatStateOf(homeLevel.ordinal.toFloat())
    var statsLevel by mutableStateOf(history.maxByOrNull { it.finishedAt }?.level ?: homeLevel)

    /** Boards swapped out from the front page, kept until the new one is started. */
    private val replaced = mutableStateMapOf<String, Game>()

    /** The last tip given on each board. Reading the same one again is free. */
    private val told = mutableMapOf<String, Pair<EventKind, Any?>>()

    private val finishedCache = mutableMapOf<String, Game>()

    init {
        for (level in Level.entries) boards[level.name] = store.active(level.name) ?: fresh(level)
        refreshDaily()
    }

    fun toneOf(screen: Screen): Level = when (screen) {
        is Screen.Play -> boards.getValue(screen.slot).level
        is Screen.Result -> history.firstOrNull { it.id == screen.id }?.level ?: homeLevel
        is Screen.Learn -> screen.technique.level
        Screen.Stats -> statsLevel
        else -> homeLevel
    }

    val suggested get() = Coach.suggest(history)
    val streak get() = Coach.streak(history, today)
    val dailyResult get() = history.firstOrNull { it.dailyDay == today }

    private fun fresh(level: Level) = Game.new(UUID.randomUUID().toString(), level, PuzzleBank.pick(level))

    fun refreshDaily() {
        today = LocalDate.now().toEpochDay()
        // A daily board that is open keeps going past midnight.
        if (openSlot == DAILY) return
        if (boards[DAILY]?.dailyDay == today) return
        val saved = store.active(DAILY)?.takeIf { it.dailyDay == today }
        boards[DAILY] = saved ?: PuzzleBank.daily(today).let { (level, puzzle) ->
            Game.new("daily-$today", level, puzzle, today)
        }
    }

    // Navigation

    /** Menu pages replace each other, so Back always leads to the front page. */
    fun goTo(tab: Screen) {
        if (tab == screen) return
        if (tab == Screen.Stats) {
            val levels = history.sortedByDescending { it.finishedAt }.map { it.level }
            statsLevel = if (homeLevel in levels) homeLevel else levels.firstOrNull() ?: homeLevel
        }
        home()
        if (tab != Screen.Home) open(tab)
    }

    fun open(screen: Screen) {
        stack += screen
    }

    fun back() {
        openSlot?.let {
            persist(it)
            retire(it)
        }
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
        refreshDaily()
    }

    fun home() {
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
        refreshDaily()
    }

    fun play(slot: String) {
        val game = boards.getValue(slot)
        clock = game.elapsed
        panel = if (game.limitReached) Panel.Limit else Panel.Pad
        open(Screen.Play(slot))
    }

    fun canBringBack(level: Level) = level.name in replaced && !boards.getValue(level.name).hasStarted

    fun newBoard(level: Level) {
        replaced[level.name] = boards.getValue(level.name)
        boards[level.name] = fresh(level)
        store.clear(level.name)
    }

    fun bringBack(level: Level) {
        val old = replaced.remove(level.name) ?: return
        boards[level.name] = old
        store.save(level.name, old)
    }

    fun playAgain(level: Level) {
        homeLevel = level
        homePosition = level.ordinal.toFloat()
        home()
        play(level.name)
    }

    fun update(settings: Settings) {
        this.settings = settings
        store.save(settings)
    }

    // Playing

    /** False while the clock stands still and the board takes no input. */
    val running get() = panel != Panel.Paused && panel != Panel.Limit

    fun tick(millis: Long) {
        clock += millis
    }

    /** Applies a change to the board, stamping it with the clock. Returns the new state. */
    fun change(slot: String, edit: (Game) -> Game): Game {
        val before = boards.getValue(slot)
        if (before.isSolved) return before
        val after = edit(before.copy(elapsed = clock))
        boards[slot] = after
        if (after.hasStarted) replaced -= slot
        if (after.limitReached) panel = Panel.Limit
        if (after.isSolved) finish(slot, after) else store.save(slot, after)
        return after
    }

    fun persist(slot: String) {
        val game = boards[slot] ?: return
        if (game.isSolved || clock == 0L) return
        val stamped = game.copy(elapsed = clock)
        boards[slot] = stamped
        store.save(slot, stamped)
    }

    fun tip(slot: String, kind: EventKind, selected: Int?) {
        val game = boards.getValue(slot)
        val step = game.nextStep()
        val shown = when (kind) {
            EventKind.NUDGE -> step?.let { Panel.Nudge(it) }
            EventKind.EXPLAIN -> step?.let { Panel.Explain(it, game.liveCandidates(), game.proof(it)) }
            EventKind.REVEAL -> game.revealTarget(selected)?.let { c ->
                val single = game.singleAt(c)
                Panel.Reveal(c, game.solution[c], single, single?.let(game::proof))
            }
            else -> Panel.Check(game.problems())
        } ?: return
        panel = shown
        val key = kind to when (shown) {
            is Panel.Reveal -> shown.cell
            is Panel.Check -> shown.cells to game.values to game.notes
            else -> step
        }
        if (told.put(game.id, key) != key) change(slot) { it.logTip(kind, (shown as? Panel.Reveal)?.cell ?: -1) }
    }

    fun restart(slot: String) {
        val game = boards.getValue(slot).restart()
        boards[slot] = game
        // The new round starts with full points, so its tips cost again.
        told -= game.id
        clock = 0
        panel = Panel.Pad
        store.save(slot, game)
    }

    private fun finish(slot: String, game: Game) {
        store.clear(slot)
        store.saveFinished(game)
        finishedCache[game.id] = game
        history = history.filter { it.id != game.id } + Analyst.summary(game, System.currentTimeMillis())
        store.save(history)
    }

    /** Called when the closing animation is over. */
    fun showResult(slot: String) {
        val game = boards.getValue(slot)
        if (!game.isSolved || openSlot != slot) return
        stack[stack.lastIndex] = Screen.Result(game.id, fresh = true)
        retire(slot)
    }

    /** Swaps a finished board for a new one, also when the player left before the animation ended. */
    fun retire(slot: String) {
        val game = boards[slot] ?: return
        if (game.isSolved && slot != DAILY) boards[slot] = fresh(game.level)
    }

    fun finished(id: String): Game? = finishedCache[id] ?: store.finished(id)?.also { finishedCache[id] = it }

    override fun onCleared() = feedback.release()

    companion object {
        const val DAILY = "DAILY"
    }
}
