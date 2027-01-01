package no.storm.sudoku

import android.content.res.Resources
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import no.storm.sudoku.engine.Game

@Composable
fun PlayScreen(model: AppModel, slot: String) {
    val palette = LocalPalette.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val round = remember(slot, view) { Round(model, slot, view, scope) }
    val game = round.game
    val panel = model.panel

    StatusBarInk(!palette.dark)
    KeepScreenOn()
    RunClock(model, slot)
    LaunchedEffect(round.blockers) {
        delay(900)
        round.blockers = emptySet()
    }

    val look = LocalResources.current.lookOf(round, panel, model.settings.highlightSame)
    val board: @Composable (Modifier) -> Unit = { modifier ->
        BoardView(
            look, modifier.sharedBoard(slot).graphicsLayer { translationX = round.shake.value.dp.toPx() / 2 }, round.waves,
            onTap = round::tapCell, canSlide = round::canSlide, onSlide = round::enter, onLens = { round.tick() },
        )
    }
    val controls: @Composable (Modifier) -> Unit = { Controls(model, slot, round, look, it) }

    // Every mistake makes the weather worse; finishing the board calms it.
    val wind by animateFloatAsState(
        if (round.closing) 0f
        else 0.18f + game.level.ordinal * 0.09f + game.mistakes.coerceAtMost(Game.MISTAKE_LIMIT) * 0.13f,
        spring(0.6f, 60f), label = "wind",
    )
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val upright = maxWidth <= maxHeight
        // Leaves room for the keys on squarish screens such as unfolded phones.
        val side = minOf(maxWidth - 4.dp, maxHeight - 304.dp)
        Isobars({ wind }, palette.ink, Modifier.fillMaxSize(), if (upright) Offset(0.5f, 0.36f) else Offset(0.25f, 0.55f))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Header(model, slot, round::togglePause)
            if (upright) {
                board(Modifier.padding(top = 4.dp).width(side))
                controls(
                    Modifier.widthIn(max = PAGE_WIDTH).fillMaxWidth().weight(1f).windowInsetsPadding(WindowInsets.navigationBars),
                )
            } else Row(
                Modifier.weight(1f).windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                ).padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.fillMaxHeight().weight(1f).zIndex(1f), Alignment.Center) { board(Modifier) }
                Spacer(Modifier.width(12.dp))
                controls(Modifier.weight(1f).widthIn(max = 480.dp).fillMaxHeight())
            }
        }
    }
}

@Composable
private fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
}

/** Counts only while the app is in front and the round is running. */
@Composable
private fun RunClock(model: AppModel, slot: String) {
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(slot, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = SystemClock.elapsedRealtime()
            while (true) {
                delay(200)
                val now = SystemClock.elapsedRealtime()
                if (model.running && !model.boards.getValue(slot).isSolved) model.tick(now - last)
                last = now
            }
        }
    }
}

/** What the board shows: the round itself, or what the open tip points at. */
private fun Resources.lookOf(round: Round, panel: Panel, highlightSame: Boolean): BoardLook {
    val game = round.game
    val selected = round.selected
    val plain = BoardLook(game.values, game.givens, game.wrongCells())
    return when (panel) {
        is Panel.Explain -> guide(panel, plain)[panel.page].look
        is Panel.Reveal -> plain.copy(
            pattern = setOf(panel.cell), region = panel.step?.regionCells().orEmpty(),
            flagged = panel.proof?.blockers.orEmpty(), closed = panel.proof?.closed.orEmpty(),
            ghosts = mapOf(panel.cell to panel.digit),
        )
        is Panel.Nudge -> plain.copy(notes = game.notes, region = nudgeCells(panel.step))
        is Panel.Check -> plain.copy(notes = game.notes, flagged = panel.cells.toSet())
        else -> plain.copy(
            notes = game.notes, selected = selected, flagged = round.blockers, hidden = panel == Panel.Paused,
            sameDigit = when {
                !highlightSame -> 0
                round.held != 0 -> round.held
                else -> selected?.let { game.values[it] } ?: 0
            },
        )
    }
}

/** The area below the board, or beside it on a wide screen. */
@Composable
private fun Controls(model: AppModel, slot: String, round: Round, look: BoardLook, modifier: Modifier) {
    val res = LocalResources.current
    fun show(panel: Panel) {
        model.panel = panel
    }
    AnimatedContent(
        model.panel, modifier,
        transitionSpec = {
            (fadeIn(tween(140)) + slideInVertically(tween(180)) { it / 14 }) togetherWith fadeOut(tween(70))
        },
        contentKey = { if (it is Panel.Explain) it.page else it::class },
        label = "panel",
    ) { p ->
        val close = Action(stringResource(R.string.close)) { show(Panel.Pad) }
        when (p) {
            Panel.Pad -> Pad(
                round.game, round.noting, round.held, round.impossible, showHelp = !model.settings.seenSlideHelp,
                onDigit = round::tapDigit, onHold = round::hold, onNoting = round::toggleNoting, onAuto = round::fillNotes,
                onErase = round::erase, onUndo = round::undo, onTips = round::openTips,
                onHelpSeen = { model.update(model.settings.copy(seenSlideHelp = true)) },
            )
            Panel.Tips -> TipMenu(close.run) { kind -> model.tip(slot, kind, round.selected) }
            is Panel.Nudge -> Told(res.nudge(p.step), close)
            is Panel.Explain -> {
                val pages = res.guide(p, look)
                Told(
                    pages[p.page].text,
                    close = if (p.page == 0) close else Action(stringResource(R.string.g_back)) { show(p.copy(page = p.page - 1)) },
                    act = when {
                        p.page < pages.lastIndex -> Action(stringResource(R.string.g_next)) { show(p.copy(page = p.page + 1)) }
                        p.step.isPlacement ->
                            Action(stringResource(R.string.enter_yourself)) { round.enterYourself(p.step.placeCell) }
                        else -> Action(stringResource(R.string.strike_out)) { round.strikeOut(p.step) }
                    },
                    title = stringResource(p.step.technique.title),
                    place = "${p.page + 1}/${pages.size}",
                )
            }
            is Panel.Reveal -> Told(
                p.step?.let(res::explain) ?: stringResource(R.string.reveal_later), close,
                Action(stringResource(R.string.enter_yourself)) { round.enterYourself(p.cell) },
                title = stringResource(R.string.reveal_title, p.digit, res.cell(p.cell)),
            )
            is Panel.Check -> Told(
                if (p.cells.isEmpty()) stringResource(R.string.check_clean)
                else pluralStringResource(R.plurals.check_found, p.cells.size, p.cells.size),
                close,
            )
            Panel.Limit -> Choice(
                stringResource(R.string.limit_title), stringResource(R.string.limit_text),
                main = Action(stringResource(R.string.limit_continue), round::continuePastLimit),
                other = Action(stringResource(R.string.limit_restart), round::restart),
            )
            Panel.Paused -> Choice(
                stringResource(R.string.paused), time(model.clock),
                main = Action(stringResource(R.string.resume)) { show(Panel.Pad) },
            )
        }
    }
}

@Composable
private fun Header(model: AppModel, slot: String, onPause: () -> Unit) {
    val palette = LocalPalette.current
    val game = model.boards.getValue(slot)
    Row(
        Modifier.fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(end = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BackArrow(palette.ink, model::back)
        Label(
            stringResource(if (slot == AppModel.DAILY) R.string.daily_short else game.level.title),
            Type.title, Modifier.weight(1f), maxLines = 1,
        )
        val mistakes = pluralStringResource(R.plurals.mistakes, game.mistakes, game.mistakes)
        if (game.mistakes > Game.MISTAKE_LIMIT) Label(mistakes, Type.small)
        else Canvas(Modifier.size(50.dp, 16.dp).semantics { contentDescription = mistakes }) {
            // Four strokes; a mistake turns one into a cross.
            for (i in 0 until Game.MISTAKE_LIMIT) {
                val x = i * 13.dp.toPx() + 2.dp.toPx()
                val hit = i < game.mistakes
                val w = 7.dp.toPx()
                val pen = 2.5.dp.toPx()
                val top = 3.dp.toPx()
                val foot = size.height - top
                drawLine(palette.ink, Offset(x, foot), Offset(x + w, top), pen, StrokeCap.Round, alpha = if (hit) 1f else 0.3f)
                if (hit) drawLine(palette.ink, Offset(x, top), Offset(x + w, foot), pen, StrokeCap.Round)
            }
        }
        val pause = stringResource(R.string.pause)
        Box(
            Modifier.press(label = pause, onClick = onPause).heightIn(min = 52.dp).padding(horizontal = 14.dp),
            Alignment.Center,
        ) { Label(time(model.clock), Type.clock, maxLines = 1) }
    }
}
