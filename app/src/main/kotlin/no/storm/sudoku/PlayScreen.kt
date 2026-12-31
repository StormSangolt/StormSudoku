package no.storm.sudoku

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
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
    val accent = palette.accent
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val waves = remember { Waves() }
    val shake = remember { Animatable(0f) }
    var selected by remember { mutableStateOf<Int?>(null) }
    var noting by remember { mutableStateOf(false) }
    var held by remember { mutableIntStateOf(0) }
    var blockers by remember { mutableStateOf(emptySet<Int>()) }
    LaunchedEffect(blockers) {
        delay(900)
        blockers = emptySet()
    }
    var closing by remember { mutableStateOf(false) }
    val settings = model.settings
    val panel = model.panel

    StatusBarInk(!palette.dark)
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
                waves.run(cell, (0..80).toSet(), 1100)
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
            scope.launch { waves.land(cell) }
            if (done.isNotEmpty()) scope.launch {
                waves.run(cell, done.flatMap { it.toList() }.toSet(), 650)
            }
            if (held != 0 && after.remaining(held) == 0) held = 0
        } else if (after != before) model.feedback.play(Cue.TICK, view, settings)
    }

    fun enter(cell: Int, digit: Int) {
        if (closing || model.panel == Panel.Limit || model.panel == Panel.Paused) return
        if (model.panel != Panel.Pad) model.panel = Panel.Pad
        val before = model.boards.getValue(slot)
        if (noting && before.values[cell] == 0 && before.notes[cell] and Grid.bit(digit) == 0) {
            val inTheWay = before.noteBlockers(cell, digit)
            if (inTheWay.isNotEmpty()) {
                // Not a mistake, just not possible: point at the digit that rules it out.
                model.feedback.play(Cue.WRONG, view, settings)
                blockers = inTheWay.toSet()
                return
            }
        }
        val after = model.change(slot) {
            if (noting) it.toggleNote(cell, digit) else it.enter(cell, digit, settings.tidyNotes)
        }
        react(before, after, cell)
    }

    val res = LocalResources.current
    /** Leaves a tip with [cell] chosen and the keys ready for a digit. */
    fun enterYourself(cell: Int) {
        noting = false
        held = 0
        selected = cell
        model.panel = Panel.Pad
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
            flagged = blockers,
            hidden = panel == Panel.Paused,
        )
        when (panel) {
            is Panel.Explain -> res.guide(panel, base)[panel.page].look
            is Panel.Reveal -> BoardLook(
                base.values, base.givens, base.wrong, pattern = setOf(panel.cell),
                region = panel.step?.regionCells().orEmpty(), flagged = panel.proof?.blockers.orEmpty(),
                closed = panel.proof?.closed.orEmpty(), ghosts = mapOf(panel.cell to panel.digit),
            )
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
            contentKey = { if (it is Panel.Explain) it.page else it::class },
            label = "panel",
        ) { p ->
            when (p) {
                Panel.Pad -> Pad(
                    game, accent, noting, held,
                    impossible = selected?.takeIf { noting && game.values[it] == 0 }?.let { c ->
                        (1..9).filter { game.noteBlockers(c, it).isNotEmpty() }.toSet()
                    }.orEmpty(),
                    showHelp = !settings.seenSlideHelp,
                    onDigit = { d ->
                        if (held != 0) held = if (held == d) 0 else d
                        else selected?.let { enter(it, d) }
                    },
                    onHold = { d -> held = if (held == d) 0 else d },
                    onNoting = { noting = !noting },
                    onAuto = {
                        if (!closing) {
                            val before = game
                            val after = model.change(slot) { it.fillNotes() }
                            if (after.notes != before.notes) {
                                model.feedback.play(Cue.PLACE, view, settings)
                                val open = (0..80).filter { after.values[it] == 0 }.toSet()
                                scope.launch { waves.run(selected ?: 40, open, 600) }
                            }
                        }
                    },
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
                    model.tip(slot, kind, selected)
                }
                is Panel.Nudge -> Told(res.nudge(p.step), accent, null, {}) { model.panel = Panel.Pad }
                is Panel.Explain -> {
                    val pages = res.guide(p, look)
                    val last = p.page == pages.lastIndex
                    Told(
                        pages[p.page].text, accent,
                        stringResource(if (!last) R.string.g_next else if (p.step.isPlacement) R.string.enter_yourself else R.string.strike_out),
                        onAct = {
                            if (!last) model.panel = p.copy(page = p.page + 1)
                            else if (p.step.isPlacement) enterYourself(p.step.placeCell)
                            else {
                                val before = game
                                model.panel = Panel.Pad
                                val after = model.change(slot) { it.carryOut(p.step, settings.tidyNotes) }
                                val cell = p.step.eliminations[0].cell
                                selected = cell
                                react(before, after, cell)
                            }
                        },
                        title = stringResource(p.step.technique.title),
                        place = "${p.page + 1}/${pages.size}",
                        close = stringResource(if (p.page == 0) R.string.close else R.string.g_back),
                    ) { model.panel = if (p.page == 0) Panel.Pad else p.copy(page = p.page - 1) }
                }
                is Panel.Reveal -> Told(
                    p.step?.let(res::explain) ?: stringResource(R.string.reveal_later),
                    accent, stringResource(R.string.enter_yourself), { enterYourself(p.cell) },
                    title = stringResource(R.string.reveal_title, p.digit, res.cell(p.cell)),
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
            model, game, slot,
            onPause = {
                if (!closing) {
                    if (panel == Panel.Paused) model.panel = Panel.Pad
                    else if (panel != Panel.Limit) model.panel = Panel.Paused
                }
            },
        )
    }

    // Every mistake makes the weather worse; finishing the board calms it.
    val wind by animateFloatAsState(
        if (closing) 0f else 0.18f + game.level.ordinal * 0.09f + game.mistakes.coerceAtMost(4) * 0.13f,
        spring(0.6f, 60f), label = "wind",
    )
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val upright = maxWidth <= maxHeight
        Isobars({ wind }, palette.ink, Modifier.fillMaxSize(), if (upright) Offset(0.5f, 0.36f) else Offset(0.25f, 0.55f))
        if (maxWidth > maxHeight) {
            Column {
                header()
                Row(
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
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                header()
                // Leaves room for the keys on squarish screens such as unfolded phones.
                val side = minOf(this@BoxWithConstraints.maxWidth - 4.dp, this@BoxWithConstraints.maxHeight - 304.dp)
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
private fun Header(model: AppModel, game: Game, slot: String, onPause: () -> Unit) {
    val palette = LocalPalette.current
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

@Composable
private fun Pad(
    game: Game, accent: Accent, noting: Boolean, held: Int, impossible: Set<Int>, showHelp: Boolean,
    onDigit: (Int) -> Unit, onHold: (Int) -> Unit, onNoting: () -> Unit, onAuto: () -> Unit,
    onErase: () -> Unit, onUndo: () -> Unit, onTips: () -> Unit, onHelpSeen: () -> Unit,
) {
    val palette = LocalPalette.current
    Column(Modifier.fillMaxSize().padding(8.dp), Arrangement.spacedBy(8.dp, Alignment.Bottom)) {
        if (showHelp) Label(
            stringResource(R.string.slide_help), Type.small,
            Modifier.press(onClick = onHelpSeen).background(palette.ground, Soft).padding(horizontal = 12.dp, vertical = 6.dp),
            palette.muted,
        )
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            val key = Modifier.weight(1f)
            Tool(Sign.UNDO, R.string.undo, key, palette.cell, palette.ink, onClick = onUndo)
            Tool(
                Sign.NOTE, R.string.notes, key.semantics { stateDescription = if (noting) "on" else "off" },
                if (noting) accent.fill else palette.cell, if (noting) accent.ink else palette.ink, onNoting,
            )
            Tool(Sign.AUTO, R.string.auto_notes, key, palette.cell, palette.ink, onAuto)
            Tool(Sign.TIP, R.string.tips, key, palette.ink, palette.ground, onTips)
        }
        Column(
            Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 220.dp).background(palette.cell, Soft).padding(4.dp),
        ) {
            for (row in 0..1) Row(Modifier.fillMaxWidth().weight(1f)) {
                for (d in if (row == 0) 1..5 else 6..9) DigitKey(
                    d, game.remaining(d), d == held, noting, d in impossible, accent, Modifier.weight(1f), { onDigit(d) }, { onHold(d) },
                )
                if (row == 1) {
                    val erase = stringResource(R.string.erase)
                    Box(
                        Modifier.weight(1f).fillMaxHeight().press(onClick = onErase).semantics { contentDescription = erase },
                        Alignment.Center,
                    ) { SignIcon(Sign.ERASE, palette.ink, Modifier.size(28.dp)) }
                }
            }
        }
    }
}

@Composable
private fun Tool(sign: Sign, text: Int, modifier: Modifier, fill: Color, ink: Color, onClick: () -> Unit) {
    Column(
        modifier.press(onClick = onClick).background(fill, Soft).heightIn(min = 56.dp).padding(vertical = 7.dp),
        Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        SignIcon(sign, ink, Modifier.size(21.dp))
        Label(stringResource(text), Type.tiny, Modifier.padding(top = 4.dp), ink, maxLines = 1)
    }
}

/** The ring around a digit shrinks as it is placed, and is gone when all nine are down. */
@Composable
private fun DigitKey(
    digit: Int, left: Int, held: Boolean, noting: Boolean, faint: Boolean, accent: Accent,
    modifier: Modifier, onClick: () -> Unit, onHold: () -> Unit,
) {
    val palette = LocalPalette.current
    val used = left <= 0
    val name = pluralStringResource(R.plurals.digit_left, left, digit, left)
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    val size by animateFloatAsState(if (down) 0.84f else 1f, spring(0.45f, 1500f), label = "key")
    val sweep by animateFloatAsState(left / 9f, spring(0.8f, 200f), label = "left")
    Box(
        modifier.fillMaxHeight()
            .combinedClickable(source, null, enabled = !used, onLongClick = onHold, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = name }
            .graphicsLayer {
                scaleX = size
                scaleY = size
            }
            .drawBehind {
                val r = minOf(this.size.minDimension / 2 - 4.dp.toPx(), 29.dp.toPx())
                // Smaller than the ring, so that the count stays readable while the digit is held.
                if (held || down) drawCircle(accent.fill, r - 5.dp.toPx())
                val pen = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round)
                val box = Size(r * 2, r * 2)
                val at = Offset(this.size.width / 2 - r, this.size.height / 2 - r)
                if (!used) {
                    drawCircle(palette.ink, r, alpha = 0.1f, style = pen)
                    drawArc(accent.fill, -90f, sweep * 360f, false, at, box, style = pen)
                }
            },
        Alignment.Center,
    ) {
        Label(
            digit.toString(),
            if (noting) Type.digit.copy(fontSize = 19.sp) else Type.digit.copy(fontWeight = FontWeight.Bold),
            Modifier.clearAndSetSemantics { },
            if (held || down) accent.ink else if (used || faint) palette.line else palette.ink,
        )
    }
}

@Composable
private fun TipMenu(accent: Accent, onClose: () -> Unit, onPick: (EventKind) -> Unit) {
    val palette = LocalPalette.current
    Column(
        Modifier.fillMaxSize().padding(8.dp).verticalScroll(rememberScrollState()),
        Arrangement.spacedBy(6.dp),
    ) {
        for ((kind, title, text) in listOf(
            Triple(EventKind.NUDGE, R.string.tip_nudge, R.string.tip_nudge_text),
            Triple(EventKind.EXPLAIN, R.string.tip_explain, R.string.tip_explain_text),
            Triple(EventKind.REVEAL, R.string.tip_reveal, R.string.tip_reveal_text),
            Triple(EventKind.CHECK, R.string.tip_check, R.string.tip_check_text),
        )) {
            Row(
                Modifier.fillMaxWidth().press { onPick(kind) }.background(palette.cell, Soft)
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
        Block(stringResource(R.string.close), Modifier.fillMaxWidth(), Color.Transparent, onClick = onClose)
    }
}

@Composable
private fun Told(
    text: String, accent: Accent, act: String?, onAct: () -> Unit, title: String? = null,
    place: String? = null, close: String = stringResource(R.string.close), onClose: () -> Unit,
) {
    val palette = LocalPalette.current
    Column(Modifier.fillMaxSize().padding(8.dp), Arrangement.spacedBy(8.dp)) {
        Column(
            Modifier.weight(1f, fill = false).fillMaxWidth().background(palette.cell, Soft).verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 16.dp),
            Arrangement.spacedBy(4.dp),
        ) {
            if (title != null) Row(verticalAlignment = Alignment.CenterVertically) {
                Label(title, Type.title, Modifier.weight(1f))
                if (place != null) Label(place, Type.small, Modifier.padding(start = 12.dp), palette.muted)
            }
            Label(text)
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Block(close, Modifier.weight(1f), onClick = onClose)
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
    Column(Modifier.fillMaxSize().padding(8.dp), Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f, fill = false).fillMaxWidth().background(palette.cell, Soft).verticalScroll(rememberScrollState()).padding(18.dp)) {
            Label(title, Type.display)
            Label(text, modifier = Modifier.padding(top = 6.dp), color = palette.muted)
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            if (second != null) Block(second, Modifier.weight(1f), onClick = onSecond)
            Block(first, Modifier.weight(1f), accent.fill, accent.ink, onFirst)
        }
    }
}
