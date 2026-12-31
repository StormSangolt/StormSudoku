package no.storm.sudoku

import android.app.Activity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

/** Dark or light status bar icons, depending on what lies behind them. */
@Composable
fun StatusBarInk(dark: Boolean) {
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = dark
    }
}

fun Accent.darkInk() = ink != Color.White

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
            drawPath(path, color, style = Stroke(3.dp.toPx(), cap = StrokeCap.Square))
        }
    }
}

/** A square-cornered, full-bleed button. Two side by side share a row edge to edge. */
@Composable
fun Block(
    text: String,
    modifier: Modifier = Modifier,
    fill: Color = LocalPalette.current.cell,
    ink: Color = LocalPalette.current.ink,
    onClick: () -> Unit,
) {
    Box(
        modifier.press(onClick = onClick).background(fill).heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        Alignment.Center,
    ) { Label(text, Type.strong, color = ink, align = TextAlign.Center) }
}

/** Scrolling page with a plain heading row, used by everything except home and play. */
@Composable
fun Page(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val palette = LocalPalette.current
    StatusBarInk(!palette.dark)
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), Arrangement.Start, Alignment.CenterVertically) {
            BackArrow(palette.ink, onBack)
            Label(title, Type.title)
        }
        Column(
            Modifier.weight(1f).widthIn(max = 620.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = 24.dp),
            content = content,
        )
    }
}
