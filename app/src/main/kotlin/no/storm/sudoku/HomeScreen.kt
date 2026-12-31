package no.storm.sudoku

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import no.storm.sudoku.engine.Level
import kotlin.math.PI
import kotlin.math.absoluteValue
import kotlin.math.cos
import kotlin.math.roundToInt

/**
 * One level fills the screen at a time. Swiping turns the wind up or down: colour, pressure lines
 * and board all follow the finger.
 */
@Composable
fun HomeScreen(model: AppModel) {
    val pager = rememberPagerState(model.homeLevel.ordinal) { Level.entries.size }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    LaunchedEffect(pager) {
        snapshotFlow { pager.currentPage }.drop(1).collect {
            model.homeLevel = Level.entries[it]
            model.feedback.play(Cue.TICK, view, model.settings)
        }
    }
    // While a finger holds the wind scale, the boards chase it instead of paging.
    var finger by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(finger != null) {
        if (finger == null) return@LaunchedEffect
        pager.scroll(MutatePriority.UserInput) {
            while (true) {
                withFrameNanos { }
                val target = finger ?: break
                val gap = target - pager.currentPage - pager.currentPageOffsetFraction
                if (gap.absoluteValue < 0.002f) {
                    // Caught up: rest until the finger moves again.
                    snapshotFlow { finger }.first { it != target }
                    continue
                }
                val page = pager.layoutInfo.pageSize + pager.layoutInfo.pageSpacing
                scrollBy(gap * page * 0.35f)
            }
        }
    }
    fun slide(to: Float?) {
        val last = finger
        finger = to
        if (to == null && last != null) scope.launch {
            pager.animateScrollToPage(last.roundToInt(), animationSpec = spring(0.75f, 380f))
        }
    }
    val position = pager.currentPage + pager.currentPageOffsetFraction
    fun go(level: Level) {
        scope.launch { pager.animateScrollToPage(level.ordinal, animationSpec = spring(0.85f, 320f)) }
    }

    LaunchedEffect(pager) {
        snapshotFlow { pager.currentPage + pager.currentPageOffsetFraction }.collect { model.homePosition = it }
    }

    StatusBarInk(!LocalPalette.current.dark)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val safe = Modifier.fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
        if (maxWidth <= maxHeight) Column(safe) {
            Top(model)
            Title(model, Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp))
            Boards(model, pager, Modifier.weight(1f).fillMaxWidth())
            LevelScale(position, Modifier.padding(horizontal = 16.dp), ::slide, ::go)
            Actions(model)
        } else Row(safe) {
            Boards(model, pager, Modifier.weight(1f).fillMaxHeight())
            Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.SpaceBetween) {
                Top(model)
                Title(model, Modifier.padding(horizontal = 20.dp))
                LevelScale(position, Modifier.padding(horizontal = 16.dp), ::slide, ::go)
                Actions(model)
            }
        }
    }
}

@Composable
private fun Top(model: AppModel) {
    val streak = model.streak
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Label("StormSudoku", Type.strong, Modifier.weight(1f))
        if (streak > 0) Label(pluralStringResource(R.plurals.streak, streak, streak), Type.small)
    }
}

@Composable
private fun Title(model: AppModel, modifier: Modifier) {
    val level = model.homeLevel
    val best = remember(model.history, level) { model.history.filter { it.level == level }.minOfOrNull { it.elapsed } }
    Column(modifier) {
        Label(stringResource(level.title), Type.level, maxLines = 1)
        val line = listOfNotNull(
            if (level == model.suggested) stringResource(R.string.suits_you) else null,
            best?.let { stringResource(R.string.best, time(it)) },
        ).joinToString(" · ")
        Row(Modifier.heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) {
            Label(
                line.ifEmpty { stringResource(R.string.no_rounds) }, Type.body, Modifier.weight(1f),
                LocalPalette.current.muted, maxLines = 2,
            )
            if (model.boards.getValue(level.name).hasStarted) Small(R.string.new_board) { model.newBoard(level) }
            else if (model.canBringBack(level)) Small(R.string.bring_back) { model.bringBack(level) }
        }
    }
}

@Composable
private fun Small(text: Int, onClick: () -> Unit) = Box(
    Modifier.press(onClick = onClick).background(LocalPalette.current.cell, Soft).heightIn(min = 46.dp)
        .padding(horizontal = 16.dp),
    Alignment.Center,
) { Label(stringResource(text), Type.strong, maxLines = 1) }

@Composable
private fun Boards(model: AppModel, pager: PagerState, modifier: Modifier) {
    HorizontalPager(
        pager, modifier, contentPadding = PaddingValues(horizontal = 18.dp), beyondViewportPageCount = 1,
    ) { page ->
        val level = Level.entries[page]
        val game = model.boards.getValue(level.name)
        // A new board drops into place.
        val drop = remember { Animatable(1f) }
        var shown by remember { mutableStateOf(game.id) }
        LaunchedEffect(game.id) {
            if (shown == game.id) return@LaunchedEffect
            shown = game.id
            drop.snapTo(0.86f)
            drop.animateTo(1f, spring(0.5f, 500f))
        }
        val play = stringResource(R.string.play) + ", " + stringResource(level.title)
        Box(Modifier.fillMaxSize().padding(vertical = 8.dp), Alignment.Center) {
            BoardView(
                BoardLook(game.values, game.givens, (0..80).filter { game.isWrong(it) }.toSet()),
                LocalPalette.current.accent,
                Modifier.graphicsLayer {
                    val away = (pager.currentPage - page + pager.currentPageOffsetFraction).coerceIn(-1f, 1f)
                    val size = (1f - away.absoluteValue * 0.16f) * drop.value
                    scaleX = size
                    scaleY = size
                    rotationZ = away * -7f
                    alpha = 1f - away.absoluteValue * 0.45f
                }.press { model.play(level.name) }.semantics { contentDescription = play }
                    .sharedBoard(level.name),
            )
        }
    }
}

/**
 * Five wind barbs from still air to storm, with a marker that follows [position]. Tap one, or hold
 * and slide: [onSlide] gets the place under the finger as 0..4, and null when it lets go.
 */
@Composable
fun LevelScale(
    position: Float, modifier: Modifier = Modifier, onSlide: (Float?) -> Unit, onPick: (Level) -> Unit,
) {
    val palette = LocalPalette.current
    val slide by rememberUpdatedState(onSlide)
    var touched by remember { mutableStateOf(false) }
    var under by remember { mutableFloatStateOf(0f) }
    val lift by animateFloatAsState(if (touched) 1f else 0f, spring(0.5f, 700f), label = "lift")
    Row(
        modifier.fillMaxWidth().background(palette.cell, Soft).drawBehind {
            val w = size.width / Level.entries.size
            // Held, the marker swells and rises with the barb inside it.
            val m = (4 - 4 * lift).dp.toPx()
            val rise = (16 * lift).dp.toPx()
            drawRoundRect(
                palette.accent.fill, Offset(position * w + m, m - rise), Size(w - 2 * m, size.height - 2 * m + rise), CornerRadius((14 + 4 * lift).dp.toPx()),
            )
        }.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val last = Level.entries.lastIndex.toFloat()
                fun at(x: Float) = (x / size.width * Level.entries.size - 0.5f).coerceIn(0f, last)
                under = at(down.position.x)
                touched = true
                try {
                    val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                    if (start != null) {
                        under = at(start.position.x)
                        slide(under)
                        horizontalDrag(start.id) {
                            it.consume()
                            under = at(it.position.x)
                            slide(under)
                        }
                    }
                } finally {
                    touched = false
                    slide(null)
                }
            }
        },
    ) {
        for (level in Level.entries) {
            val on = (position - level.ordinal).absoluteValue < 0.5f
            val name = stringResource(level.title)
            Box(
                Modifier.weight(1f).press { onPick(level) }.heightIn(min = 54.dp).semantics {
                    contentDescription = name
                    selected = on
                },
                Alignment.Center,
            ) {
                WindBarb(
                    level, if (on) palette.accent.ink else palette.ink,
                    Modifier.graphicsLayer {
                        val near = lift * swell(under - level.ordinal)
                        scaleX = 1f + 0.5f * near
                        scaleY = scaleX
                        translationY = -9.dp.toPx() * near
                    },
                )
            }
        }
    }
}

/** How much a barb grows, [away] steps from the finger: fully under it, and fading out past its neighbours. */
internal fun swell(away: Float): Float {
    val x = away.absoluteValue / 1.8f
    return if (x >= 1f) 0f else (1f + cos(x * PI.toFloat())) / 2f
}

@Composable
private fun Actions(model: AppModel) {
    val palette = LocalPalette.current
    val slot = model.homeLevel.name
    val game = model.boards.getValue(slot)
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Block(
                if (game.hasStarted) stringResource(R.string.resume_at, time(game.elapsed)) else stringResource(R.string.play),
                Modifier.weight(1f).heightIn(min = 68.dp), palette.accent.fill, palette.accent.ink,
            ) { model.play(slot) }
            Daily(model, Modifier.weight(1f))
        }
    }
}

/** Today's board, with the past week as seven points. */
@Composable
private fun Daily(model: AppModel, modifier: Modifier) {
    val palette = LocalPalette.current
    val game = model.boards.getValue(AppModel.DAILY)
    val result = model.dailyResult
    val done = remember(model.history) { model.history.mapNotNull { it.dailyDay }.toSet() }
    Column(
        modifier.press {
            if (result != null) model.open(Screen.Result(result.id, false)) else model.play(AppModel.DAILY)
        }.background(palette.cell, Soft).heightIn(min = 68.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        Arrangement.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(stringResource(R.string.daily_short), Type.strong, Modifier.weight(1f), maxLines = 1)
            Canvas(Modifier.size(58.dp, 8.dp)) {
                val r = 2.6.dp.toPx()
                for (i in 0..6) {
                    val at = Offset(r + i * (size.width - 2 * r) / 6, size.height / 2)
                    if (model.today - 6 + i in done) drawCircle(palette.accent.fill, r * 1.2f, at)
                    else drawCircle(palette.ink, r, at, alpha = if (i == 6) 1f else 0.35f, style = Stroke(1.3.dp.toPx()))
                }
            }
        }
        Label(
            when {
                result != null -> stringResource(R.string.daily_done, result.score)
                game.hasStarted -> stringResource(R.string.resume_at, time(game.elapsed))
                else -> stringResource(game.level.title)
            },
            Type.small, color = palette.muted, maxLines = 1,
        )
    }
}
