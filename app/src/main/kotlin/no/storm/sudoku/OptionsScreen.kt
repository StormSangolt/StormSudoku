package no.storm.sudoku

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
fun OptionsScreen(model: AppModel) {
    val palette = LocalPalette.current
    val s = model.settings
    Page(stringResource(R.string.options), model::back) {
        Label(stringResource(R.string.o_theme), Type.strong, Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(bottom = 12.dp), Arrangement.spacedBy(8.dp)) {
            for ((choice, text) in listOf(
                ThemeChoice.SYSTEM to R.string.o_theme_system,
                ThemeChoice.LIGHT to R.string.o_theme_light,
                ThemeChoice.DARK to R.string.o_theme_dark,
            )) {
                val on = s.theme == choice
                Block(
                    stringResource(text), Modifier.weight(1f).semantics { selected = on },
                    if (on) palette.accent.fill else palette.cell, if (on) palette.accent.ink else palette.ink,
                ) { model.update(s.copy(theme = choice)) }
            }
        }
        Toggle(R.string.o_sound, null, s.sound) { model.update(s.copy(sound = it)) }
        Toggle(R.string.o_vibration, null, s.vibration) { model.update(s.copy(vibration = it)) }
        Toggle(R.string.o_tidy, R.string.o_tidy_text, s.tidyNotes) { model.update(s.copy(tidyNotes = it)) }
        Toggle(R.string.o_same, R.string.o_same_text, s.highlightSame) { model.update(s.copy(highlightSame = it)) }
        Label(stringResource(R.string.o_controls), Type.strong, Modifier.padding(start = 20.dp, top = 24.dp, bottom = 4.dp))
        Label(stringResource(R.string.o_controls_text), modifier = Modifier.padding(horizontal = 20.dp), color = palette.muted)
        Label(
            stringResource(R.string.o_font), Type.small, Modifier.padding(horizontal = 20.dp, vertical = 28.dp), palette.muted,
        )
    }
}

@Composable
private fun Toggle(title: Int, text: Int?, on: Boolean, onChange: (Boolean) -> Unit) {
    val palette = LocalPalette.current
    val x by animateFloatAsState(if (on) 1f else 0f, spring(0.7f, 900f), label = "toggle")
    Row(
        Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Label(stringResource(title))
            if (text != null) Label(stringResource(text), Type.small, color = palette.muted)
        }
        Canvas(Modifier.size(48.dp, 26.dp)) {
            val m = 4.dp.toPx()
            val knob = size.height - 2 * m
            drawRoundRect(lerp(palette.line, palette.accent.fill, x), cornerRadius = CornerRadius(size.height / 2))
            drawCircle(
                lerp(palette.ground, palette.accent.ink, x), knob / 2,
                Offset(m + knob / 2 + (size.width - knob - 2 * m) * x, size.height / 2),
            )
        }
    }
}
