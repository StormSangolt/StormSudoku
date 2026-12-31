package no.storm.sudoku

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import no.storm.sudoku.engine.EventKind
import no.storm.sudoku.engine.Game
import no.storm.sudoku.engine.Grid
import no.storm.sudoku.engine.Scoring

@Composable
fun PlayScreen(model: AppModel, slot: String) {
    val palette = LocalPalette.current
    val game = model.boards.getValue(slot)
    val accent = palette.accent(game.level)
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val waves = remember { Waves() }
    val shake = remember { Animatable(0f) }
    var selected by remember { mutableStateOf<Int?>(null) }
    var noting by remember { mutableStateOf(false) }
    var held by remember { mutableIntStateOf(0) }
    var closing by remember { mutableStateOf(false) }
    val settings = model.settings
    val panel = model.panel

    StatusBarInk(accent.darkInk())
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(slot) {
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

    /** Sound, vibration and motion for whatever just changed on the board. */
    fun react(before: Game, after: Game, cell: Int) {
        if (after.isSolved && !before.isSolved) {
            closing = true
            selected = null
            model.feedback.play(Cue.WIN, view, settings)
            scope.launch {
                waves.run(cell, (0..80).toSet(), accent.fill, 1100)
                model.showResult(slot)
            }
            return
        }
        if (after.mistakes > before.mistakes) {
            model.feedback.play(Cue.WRONG, view, settings)
            scope.launch {
                shake.snapTo(14f)
                shake.animateTo(0f, spring(0.25f, 900f))
            }
        } else if (after.values[cell] != before.values[cell] && after.isLocked(cell)) {
            val done = Grid.unitsOf[cell].map { Grid.units[it] }.filter { u -> u.all { after.isLocked(it) } }
            model.feedback.play(if (done.isEmpty()) Cue.PLACE else Cue.UNIT, view, settings)
            if (done.isNotEmpty()) scope.launch {
                waves.run(cell, done.flatMap { it.toList() }.toSet(), accent.fill, 650)
            }
            if (held != 0 && after.remaining(held) == 0) held = 0
        } else if (after != before) model.feedback.play(Cue.TICK, view, settings)
    }

    fun enter(cell: Int, digit: Int) {
        if (closing || model.panel == Panel.Limit || model.panel == Panel.Paused) return
        val before = model.boards.getValue(slot)
        val after = model.change(slot) {
            if (noting) it.toggleNote(cell, digit) else it.enter(cell, digit, settings.tidyNotes)
        }
        react(before, after, cell)
    }

    val look = run {
        val value = selected?.let { game.values[it] } ?: 0
        val base = BoardLook(
            values = game.values,
            givens = game.givens,
            wrong = (0..80).filter { game.isWrong(it) }.toSet(),
            notes = game.notes,
            selected = selected,
            sameDigit = if (!settings.highlightSame) 0 else if (held != 0) held else value,
            hidden = panel == Panel.Paused,
        )
        when (panel) {
            is Panel.Explain -> base.explaining(panel.step, panel.candidates)
            is Panel.Nudge -> BoardLook(base.values, base.givens, base.wrong, base.notes, region = nudgeCells(panel.step))
            is Panel.Check -> BoardLook(base.values, base.givens, base.wrong, base.notes, flagged = panel.cells.toSet())
            else -> base
        }
    }

    val board: @Composable (Modifier) -> Unit = { modifier ->
        BoardView(
            look, accent, modifier.sharedBoard(slot).graphicsLayer { translationX = shake.value.dp.toPx() / 2 }, waves,
            onTap = { cell ->
                if (!closing && panel != Panel.Paused && panel != Panel.Limit) {
                    if (panel !is Panel.Pad) model.panel = Panel.Pad
                    selected = cell
                    if (held != 0 && !game.isLocked(cell) && game.values[cell] != held) enter(cell, held)
                }
            },
            canSlide = { !closing && !model.boards.getValue(slot).isLocked(it) && model.running && held == 0 },
            onSlide = ::enter,
            onLens = { model.feedback.play(Cue.TICK, view, settings.copy(sound = false)) },
        )
    }

    val controls: @Composable (Modifier) -> Unit = { modifier ->
        AnimatedContent(
            panel, modifier,
            transitionSpec = {
                (fadeIn(tween(140)) + slideInVertically(tween(180)) { it / 14 }) togetherWith fadeOut(tween(70))
            },
            contentKey = { it::class },
            label = "panel",
        ) { p ->
            when (p) {
                Panel.Pad -> Pad(
                    game, accent, noting, held,
                    showHelp = !settings.seenSlideHelp,
                    onDigit = { d ->
                        if (held != 0) held = if (held == d) 0 else d
                        else selected?.let { enter(it, d) }
                    },
                    onHold = { d -> held = if (held == d) 0 else d },
                    onNoting = { noting = !noting },
                    onErase = {
                        selected?.let { c ->
                            val before = game
                            react(before, model.change(slot) { it.erase(c) }, c)
                        }
                    },
                    onUndo = { if (!closing) model.change(slot) { it.undo() } },
                    onTips = { if (!closing) model.panel = Panel.Tips },
                    onHelpSeen = { model.update(settings.copy(seenSlideHelp = true)) },
                )
                Panel.Tips -> TipMenu(accent, onClose = { model.panel = Panel.Pad }) { kind ->
                    val before = game
                    val cell = if (kind == EventKind.REVEAL) game.revealTarget(selected) else null
                    model.tip(slot, kind, selected)
                    if (cell != null) {
                        selected = cell
                        react(before, model.boards.getValue(slot), cell)
                    }
                }
                is Panel.Nudge -> Told(LocalResources.current.nudge(p.step), accent, null, {}) { model.panel = Panel.Pad }
                is Panel.Explain -> Told(
                    LocalResources.current.explain(p.step), accent,
                    stringResource(if (p.step.isPlacement) R.string.fill_in else R.string.strike_out),
                    onAct = {
                        val before = game
                        model.panel = Panel.Pad
                        val after = model.change(slot) { it.carryOut(p.step, settings.tidyNotes) }
                        val cell = if (p.step.isPlacement) p.step.placeCell else p.step.eliminations[0].cell
                        selected = cell
                        react(before, after, cell)
                    },
                    title = stringResource(p.step.technique.title),
                ) { model.panel = Panel.Pad }
                is Panel.Check -> Told(
                    if (p.cells.isEmpty()) stringResource(R.string.check_clean)
                    else pluralStringResource(R.plurals.check_found, p.cells.size, p.cells.size),
                    accent, null, {},
                ) { model.panel = Panel.Pad }
                Panel.Limit -> Choice(
                    stringResource(R.string.limit_title), stringResource(R.string.limit_text), accent,
                    stringResource(R.string.limit_continue), {
                        model.change(slot) { it.continuePastLimit() }
                        model.panel = Panel.Pad
                    },
                    stringResource(R.string.limit_restart), {
                        selected = null
                        held = 0
                        model.restart(slot)
                    },
                )
                Panel.Paused -> Choice(
                    stringResource(R.string.paused), time(model.clock), accent,
                    stringResource(R.string.resume), { model.panel = Panel.Pad }, null, {},
                )
            }
        }
    }

    val header: @Composable () -> Unit = {
        Header(
            model, game, slot, accent,
            onPause = {
                if (!closing) {
                    if (panel == Panel.Paused) model.panel = Panel.Pad
                    else if (panel != Panel.Limit) model.panel = Panel.Paused
                }
            },
        )
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth > maxHeight) {
            Column {
                header()
                Row(
                    Modifier.weight(1f).windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                    ).padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.fillMaxHeight().weight(1f).zIndex(1f), Alignment.Center) { board(Modifier) }
                    Spacer(Modifier.width(12.dp))
                    controls(Modifier.weight(1f).widthIn(max = 480.dp).fillMaxHeight())
                }
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                header()
                // Leaves room for the keys on squarish screens such as unfolded phones.
                val side = minOf(this@BoxWithConstraints.maxWidth - 8.dp, this@BoxWithConstraints.maxHeight - 330.dp)
                board(Modifier.padding(top = 4.dp).width(side))
                controls(
                    Modifier.widthIn(max = 620.dp).fillMaxWidth().weight(1f)
                        .windowInsetsPadding(WindowInsets.navigationBars),
                )
            }
        }
    }
}

@Composable
private fun Header(model: AppModel, game: Game, slot: String, accent: Accent, onPause: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(accent.fill)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BackArrow(accent.ink, model::back)
        Label(
            stringResource(if (slot == AppModel.DAILY) R.string.daily_short else game.level.title),
            Type.title, Modifier.weight(1f), accent.ink, maxLines = 1,
        )
        val mistakes = pluralStringResource(R.plurals.mistakes, game.mistakes, game.mistakes)
        if (game.mistakes > Game.MISTAKE_LIMIT) {
            Label(mistakes, Type.small, color = accent.ink)
        } else Canvas(Modifier.size(62.dp, 14.dp).semantics { contentDescription = mistakes }) {
            val w = 14.dp.toPx()
            for (i in 0 until Game.MISTAKE_LIMIT) {
                val x = i * 16.dp.toPx()
                drawRect(accent.ink, Offset(x, 0f), Size(w, w), alpha = if (i < game.mistakes) 1f else 0.22f)
                if (i < game.mistakes) {
                    val m = w * 0.25f
                    drawLine(accent.fill, Offset(x + m, w - m), Offset(x + w - m, m), 2.dp.toPx())
                }
            }
        }
        val pause = stringResource(R.string.pause)
        Box(
            Modifier.press(label = pause, onClick = onPause).heightIn(min = 52.dp).padding(horizontal = 14.dp),
            Alignment.Center,
        ) { Label(time(model.clock), Type.clock, color = accent.ink, maxLines = 1) }
    }
}

@Composable
private fun Pad(
    game: Game, accent: Accent, noting: Boolean, held: Int, showHelp: Boolean,
    onDigit: (Int) -> Unit, onHold: (Int) -> Unit, onNoting: () -> Unit,
    onErase: () -> Unit, onUndo: () -> Unit, onTips: () -> Unit, onHelpSeen: () -> Unit,
) {
    val palette = LocalPalette.current
    Column(Modifier.fillMaxSize().padding(4.dp), Arrangement.spacedBy(4.dp, Alignment.Bottom)) {
        if (showHelp) {
            Label(
                stringResource(R.string.slide_help), Type.small,
                Modifier.press(onClick = onHelpSeen).padding(horizontal = 12.dp, vertical = 6.dp), palette.muted,
            )
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(1.dp)) {
            val cell = Modifier.weight(1f)
            Block(stringResource(R.string.undo), cell, onClick = onUndo)
            Block(
                stringResource(R.string.notes), cell.semantics { stateDescription = if (noting) "on" else "off" },
                if (noting) accent.fill else palette.cell, if (noting) accent.ink else palette.ink, onNoting,
            )
            Block(stringResource(R.string.tips), cell, palette.ink, palette.ground, onTips)
        }
        for (row in 0..1) Row(Modifier.fillMaxWidth().weight(1f, fill = false), Arrangement.spacedBy(1.dp)) {
            for (d in if (row == 0) 1..5 else 6..9) {
                DigitKey(d, game.remaining(d), d == held, noting, accent, Modifier.weight(1f), { onDigit(d) }, { onHold(d) })
            }
            if (row == 1) Box(
                Modifier.weight(1f).press(onClick = onErase).background(palette.cell)
                    .heightIn(min = 60.dp, max = 116.dp).fillMaxHeight(),
                Alignment.Center,
            ) { Label(stringResource(R.string.erase), Type.strong, maxLines = 1) }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun DigitKey(
    digit: Int, left: Int, held: Boolean, noting: Boolean, accent: Accent,
    modifier: Modifier, onClick: () -> Unit, onHold: () -> Unit,
) {
    val palette = LocalPalette.current
    val used = left <= 0
    val ink = if (held) accent.ink else if (used) palette.line else palette.ink
    val name = pluralStringResource(R.plurals.digit_left, left, digit, left)
    Column(
        modifier.background(if (held) accent.fill else palette.cell)
            .combinedClickable(enabled = !used, onLongClick = onHold, onClick = onClick)
            .heightIn(min = 60.dp, max = 116.dp).fillMaxHeight()
            .semantics(mergeDescendants = true) { contentDescription = name },
        Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        Column(Modifier.clearAndSetSemantics { }, horizontalAlignment = Alignment.CenterHorizontally) {
            Label(digit.toString(), if (noting) Type.title else Type.display, color = ink)
            // One tick for each of this digit still to place.
            Canvas(Modifier.size(35.dp, 4.dp)) {
                val s = 3.dp.toPx()
                val step = 4.dp.toPx()
                val start = (size.width - left * step + (step - s)) / 2
                repeat(left) { drawRect(ink, Offset(start + it * step, 0f), Size(s, s), alpha = 0.6f) }
            }
        }
    }
}

@Composable
private fun TipMenu(accent: Accent, onClose: () -> Unit, onPick: (EventKind) -> Unit) {
    val palette = LocalPalette.current
    Column(
        Modifier.fillMaxSize().padding(4.dp).verticalScroll(rememberScrollState()),
        Arrangement.spacedBy(1.dp),
    ) {
        for ((kind, title, text) in listOf(
            Triple(EventKind.NUDGE, R.string.tip_nudge, R.string.tip_nudge_text),
            Triple(EventKind.EXPLAIN, R.string.tip_explain, R.string.tip_explain_text),
            Triple(EventKind.REVEAL, R.string.tip_reveal, R.string.tip_reveal_text),
            Triple(EventKind.CHECK, R.string.tip_check, R.string.tip_check_text),
        )) {
            Row(
                Modifier.fillMaxWidth().press { onPick(kind) }.background(palette.cell)
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Label(stringResource(title), Type.strong)
                    Label(stringResource(text), Type.small, color = palette.muted)
                }
                Label("−${Scoring.tipCost(kind)}", Type.strong, Modifier.padding(start = 12.dp), palette.muted)
            }
        }
        Block(stringResource(R.string.close), Modifier.fillMaxWidth(), palette.ground, onClick = onClose)
    }
}

@Composable
private fun Told(
    text: String, accent: Accent, act: String?, onAct: () -> Unit, title: String? = null, onClose: () -> Unit,
) {
    val palette = LocalPalette.current
    Column(Modifier.fillMaxSize().padding(4.dp)) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            Arrangement.spacedBy(4.dp),
        ) {
            if (title != null) Label(title, Type.title)
            Label(text)
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(1.dp)) {
            Block(stringResource(R.string.close), Modifier.weight(1f), onClick = onClose)
            if (act != null) Block(act, Modifier.weight(1f), accent.fill, accent.ink, onAct)
        }
    }
}

@Composable
private fun Choice(
    title: String, text: String, accent: Accent,
    first: String, onFirst: () -> Unit, second: String?, onSecond: () -> Unit,
) {
    val palette = LocalPalette.current
    Column(Modifier.fillMaxSize().padding(4.dp)) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Label(title, Type.display)
            Label(text, modifier = Modifier.padding(top = 6.dp), color = palette.muted)
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(1.dp)) {
            if (second != null) Block(second, Modifier.weight(1f), onClick = onSecond)
            Block(first, Modifier.weight(1f), accent.fill, accent.ink, onFirst)
        }
    }
}
