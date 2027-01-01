package no.storm.sudoku

import android.app.Activity
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import kotlin.math.absoluteValue
import no.storm.sudoku.engine.Level

/** Dark or light status bar icons, depending on what lies behind them. */
@Composable
fun StatusBarInk(dark: Boolean) {
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = dark
    }
}

@Composable
fun BackArrow(color: Color, onClick: () -> Unit) {
    val back = stringResource(R.string.back)
    Box(
        Modifier.press(onClick = onClick).size(52.dp).semantics { contentDescription = back },
        Alignment.Center,
    ) {
        Canvas(Modifier.size(11.dp, 19.dp)) {
            val path = Path().apply {
                moveTo(size.width, 0f)
                lineTo(0f, size.height / 2)
                lineTo(size.width, size.height)
            }
            drawPath(path, color, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
fun Block(
    text: String,
    modifier: Modifier = Modifier,
    fill: Color = LocalPalette.current.cell,
    ink: Color = LocalPalette.current.ink,
    onClick: () -> Unit,
) {
    Box(
        modifier.press(onClick = onClick).background(fill, Soft).heightIn(min = 58.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        Alignment.Center,
    ) { Label(text, Type.strong, color = ink, align = TextAlign.Center) }
}

/** Line drawings on a 24 unit grid. */
enum class Sign(val path: String, val pen: Float = 2f) {
    UNDO("M9 14L4 9L9 4M4 9H14.5A5.5 5.5 0 0 1 14.5 20H11"),
    ERASE("M9 6H21V18H9L3 12ZM12.5 9.5L17 14.5M17 9.5L12.5 14.5"),
    NOTE("M4 20L5 15.5L16 4.5L19.5 8L8.5 19ZM13.5 7L17 10.5"),
    AUTO("M5.5 5.5h.01M12 5.5h.01M18.5 5.5h.01M5.5 12h.01M12 12h.01M18.5 12h.01M5.5 18.5h.01M12 18.5h.01M18.5 18.5h.01", 3.4f),
    BOARD("M4 4H20V20H4ZM9.4 4V20M14.6 4V20M4 9.4H20M4 14.6H20"),
    SHAPES("M7 17L12 7L17.5 14.5M4.6 17a2.4 2.4 0 1 0 4.8 0a2.4 2.4 0 1 0 -4.8 0M9.6 6a2.4 2.4 0 1 0 4.8 0a2.4 2.4 0 1 0 -4.8 0M15.6 16a2.4 2.4 0 1 0 4.8 0a2.4 2.4 0 1 0 -4.8 0"),
    CURVE("M4 19L9 11.5L13 15L20 5M4 21.5H20"),
    SLIDERS("M4 8H13M18 8H20M4 16H6M11 16H20M13 8a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0M6 16a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0"),
    TIP("M13 3L5 13.5H11L10 21L18.5 10.5H12.5Z"),
}

@Composable
fun SignIcon(sign: Sign, color: Color, modifier: Modifier = Modifier) {
    val path = remember(sign) { PathParser().parsePathString(sign.path).toPath() }
    Canvas(modifier.size(24.dp)) {
        scale(size.width / 24f, Offset.Zero) {
            drawPath(path, color, style = Stroke(sign.pen, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** The weather map symbol for wind: more and heavier feathers mean more wind. */
@Composable
fun WindBarb(level: Level, color: Color, modifier: Modifier = Modifier) = Canvas(modifier.size(30.dp)) {
    val u = size.width / 30f
    val stroke = 2.2f * u
    val foot = Offset(5 * u, 25 * u)
    val head = Offset(23 * u, 7 * u)
    fun along(t: Float) = Offset(head.x + (foot.x - head.x) * t, head.y + (foot.y - head.y) * t)
    fun feather(t: Float, length: Float) = drawLine(
        color, along(t), along(t) + Offset(-length * u * 0.35f, -length * u), stroke, StrokeCap.Round,
    )
    fun pennant(t: Float) = drawPath(
        Path().apply {
            along(t).let { moveTo(it.x, it.y) }
            (along(t) + Offset(-3 * u, -8.5f * u)).let { lineTo(it.x, it.y) }
            along(t + 0.24f).let { lineTo(it.x, it.y) }
            close()
        },
        color,
    )
    drawLine(color, foot, head, stroke, StrokeCap.Round)
    drawCircle(color, 2.6f * u, foot)
    when (level) {
        Level.EASY -> feather(0.18f, 4.5f)
        Level.MEDIUM -> feather(0f, 8.5f)
        Level.HARD -> { feather(0f, 8.5f); feather(0.2f, 8.5f); feather(0.4f, 4.5f) }
        Level.EXPERT -> { pennant(0f); feather(0.42f, 8.5f) }
        Level.EXTREME -> { pennant(0f); pennant(0.28f); feather(0.68f, 8.5f) }
    }
}

/** Scrolling page. Menu pages have no [onBack] and lead with a large heading, like the front page. */
@Composable
fun Page(title: String, onBack: (() -> Unit)? = null, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val palette = LocalPalette.current
    StatusBarInk(!palette.dark)
    Column(modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars), horizontalAlignment = Alignment.CenterHorizontally) {
        if (onBack != null) Row(Modifier.fillMaxWidth(), Arrangement.Start, Alignment.CenterVertically) {
            BackArrow(palette.ink, onBack)
            Label(title, Type.title)
        }
        Column(
            Modifier.weight(1f).widthIn(max = PAGE_WIDTH).fillMaxWidth().verticalScroll(rememberScrollState())
                .then(if (onBack != null) Modifier.windowInsetsPadding(WindowInsets.navigationBars) else Modifier)
                .padding(bottom = 24.dp),
        ) {
            if (onBack == null) Label(
                title, Type.level, Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 12.dp), maxLines = 1,
            )
            content()
        }
    }
}

val MENU_HEIGHT = 66.dp

/** Text and charts get no wider than this on tablets and unfolded phones. */
val PAGE_WIDTH = 620.dp

/** Reads a chart by touch: [onScrub] gets the place under the finger, 0..1 from left to right. */
fun Modifier.scrub(key: Any?, onScrub: (Float) -> Unit): Modifier = this
    .pointerInput(key) { detectTapGestures { onScrub((it.x / size.width).coerceIn(0f, 1f)) } }
    .pointerInput(key) {
        detectHorizontalDragGestures { change, _ ->
            change.consume()
            onScrub((change.position.x / size.width).coerceIn(0f, 1f))
        }
    }

/** Always in the same place on the four main pages, with a marker that glides to the open one. */
@Composable
fun Menu(open: Int, onPick: (Screen) -> Unit) {
    val palette = LocalPalette.current
    var shown by remember { mutableIntStateOf(open.coerceAtLeast(0)) }
    if (open >= 0) shown = open
    val at by animateFloatAsState(shown.toFloat(), spring(0.72f, 420f), label = "menu")
    Box(Modifier.fillMaxWidth().background(palette.ground).navigationBarsPadding(), Alignment.Center) {
        Row(
            Modifier.widthIn(max = PAGE_WIDTH).fillMaxWidth().height(MENU_HEIGHT).padding(horizontal = 8.dp).drawBehind {
                val w = size.width / Screen.TABS.size
                val mark = Size(52.dp.toPx(), 30.dp.toPx())
                drawRoundRect(
                    palette.accent.fill, Offset(w * (at + 0.5f) - mark.width / 2, 6.dp.toPx()), mark, CornerRadius(mark.height / 2),
                )
            },
        ) {
            for ((i, item) in listOf(
                Sign.BOARD to R.string.play, Sign.SHAPES to R.string.school,
                Sign.CURVE to R.string.stats, Sign.SLIDERS to R.string.options,
            ).withIndex()) {
                val on = (at - i).absoluteValue < 0.5f
                Column(
                    Modifier.weight(1f).press { onPick(Screen.TABS[i]) }.height(MENU_HEIGHT).padding(top = 10.dp)
                        .semantics(mergeDescendants = true) { selected = shown == i },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    SignIcon(item.first, if (on) palette.accent.ink else palette.ink, Modifier.size(22.dp))
                    Label(
                        stringResource(item.second), Type.tiny, Modifier.padding(top = 7.dp),
                        if (shown == i) palette.ink else palette.muted, maxLines = 1,
                    )
                }
            }
        }
    }
}
