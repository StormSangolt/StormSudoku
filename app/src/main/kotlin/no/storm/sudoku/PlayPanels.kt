package no.storm.sudoku

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import no.storm.sudoku.engine.EventKind
import no.storm.sudoku.engine.Game
import no.storm.sudoku.engine.Scoring

// What can stand below the board while playing. See [Panel].

@Composable
fun Pad(
    game: Game, noting: Boolean, held: Int, impossible: Set<Int>, showHelp: Boolean,
    onDigit: (Int) -> Unit, onHold: (Int) -> Unit, onNoting: () -> Unit, onAuto: () -> Unit,
    onErase: () -> Unit, onUndo: () -> Unit, onTips: () -> Unit, onHelpSeen: () -> Unit,
) {
    val palette = LocalPalette.current
    val accent = palette.accent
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
                Sign.NOTE, R.string.notes, key.semantics { toggleableState = ToggleableState(noting) },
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
                    d, game.remaining(d), d == held, noting, d in impossible, Modifier.weight(1f), { onDigit(d) }, { onHold(d) },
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
    digit: Int, left: Int, held: Boolean, noting: Boolean, faint: Boolean,
    modifier: Modifier, onClick: () -> Unit, onHold: () -> Unit,
) {
    val palette = LocalPalette.current
    val accent = palette.accent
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
fun TipMenu(onClose: () -> Unit, onPick: (EventKind) -> Unit) {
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

/** A button in a panel: what it says and what it does. */
class Action(val text: String, val run: () -> Unit)

/** Something the player asked to be told, with a way out and sometimes a way on. */
@Composable
fun Told(text: String, close: Action, act: Action? = null, title: String? = null, place: String? = null) {
    val palette = LocalPalette.current
    Sheet(close, act) {
        if (title != null) Row(verticalAlignment = Alignment.CenterVertically) {
            Label(title, Type.title, Modifier.weight(1f))
            if (place != null) Label(place, Type.small, Modifier.padding(start = 12.dp), palette.muted)
        }
        Label(text)
    }
}

/** Stops the round until the player picks [main] or [other]. */
@Composable
fun Choice(title: String, text: String, main: Action, other: Action? = null) = Sheet(other, main) {
    Label(title, Type.display)
    Label(text, color = LocalPalette.current.muted)
}

/** Text that scrolls when it has to, above one or two buttons. [main] stands out. */
@Composable
private fun Sheet(other: Action?, main: Action?, content: @Composable ColumnScope.() -> Unit) {
    val palette = LocalPalette.current
    Column(Modifier.fillMaxSize().padding(8.dp), Arrangement.spacedBy(8.dp)) {
        Column(
            Modifier.weight(1f, fill = false).fillMaxWidth().background(palette.cell, Soft).verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 16.dp),
            Arrangement.spacedBy(4.dp), content = content,
        )
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            if (other != null) Block(other.text, Modifier.weight(1f), onClick = other.run)
            if (main != null) Block(main.text, Modifier.weight(1f), palette.accent.fill, palette.accent.ink, main.run)
        }
    }
}
