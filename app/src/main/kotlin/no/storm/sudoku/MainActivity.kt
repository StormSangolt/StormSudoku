package no.storm.sudoku

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val model: AppModel by viewModels {
        viewModelFactory { initializer { AppModel(application) } }
    }

    /** Phones set to Nynorsk or plain "Norwegian" should get the Norwegian texts too. */
    override fun attachBaseContext(base: Context) {
        val language = base.resources.configuration.locales[0].language
        if (language != "nn" && language != "no") return super.attachBaseContext(base)
        val config = Configuration(base.resources.configuration)
        config.setLocale(Locale.forLanguageTag("nb-NO"))
        super.attachBaseContext(base.createConfigurationContext(config))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            navigationBarStyle = SystemBarStyle.auto(0, 0),
        )
        setContent { App(model) }
    }

    override fun onResume() {
        super.onResume()
        model.refreshDaily()
    }

    override fun onStop() {
        (model.screen as? Screen.Play)?.let { model.persist(it.slot) }
        super.onStop()
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
class Scopes(val shared: SharedTransitionScope, val visibility: AnimatedVisibilityScope)

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalScopes = compositionLocalOf<Scopes?> { null }

/** Lets the dot pattern on the home screen grow into the board, and back. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedBoard(slot: String): Modifier {
    val scopes = LocalScopes.current ?: return this
    return with(scopes.shared) {
        this@sharedBoard.sharedBounds(rememberSharedContentState("board-$slot"), scopes.visibility)
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun App(model: AppModel) {
    val dark = when (model.settings.theme) {
        ThemeChoice.SYSTEM -> isSystemInDarkTheme()
        ThemeChoice.LIGHT -> false
        ThemeChoice.DARK -> true
    }
    CompositionLocalProvider(LocalNight provides dark) {
        BackHandler(model.stack.size > 1) { model.back() }
        val screen = model.screen
        val target = if (screen == Screen.Home) model.homePosition else model.toneOf(screen).ordinal.toFloat()
        val tone by animateFloatAsState(
            target, spring(1f, if (screen == Screen.Home) 3000f else 300f), label = "tone",
        )
        ToneAt(tone) {
            Weather(screen, tone)
            SharedTransitionLayout(Modifier.fillMaxSize()) {
                val shared = this
                val saved = rememberSaveableStateHolder()
                AnimatedContent(screen, transitionSpec = { change(initialState, targetState) }, label = "screen") { shown ->
                    CompositionLocalProvider(LocalScopes provides Scopes(shared, this)) {
                        if (shown.tab >= 0) saved.SaveableStateProvider(shown.tab) {
                            Box(Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = MENU_HEIGHT)) {
                                when (shown) {
                                    Screen.School -> SchoolScreen(model)
                                    Screen.Stats -> StatsScreen(model)
                                    Screen.Options -> OptionsScreen(model)
                                    else -> HomeScreen(model)
                                }
                            }
                        } else Toned(model.toneOf(shown)) {
                            when (shown) {
                                is Screen.Play -> PlayScreen(model, shown.slot)
                                is Screen.Result -> ResultScreen(model, shown.id, shown.fresh)
                                is Screen.Learn -> LearnScreen(model, shown.technique)
                                else -> Unit
                            }
                        }
                    }
                }
            }
            AnimatedVisibility(
                screen.tab >= 0, Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(spring(0.85f, 500f)) { it } + fadeIn(),
                exit = slideOutVertically(tween(160)) { it } + fadeOut(tween(120)),
            ) { Menu(screen.tab, model::goTo) }
        }
    }
}

/** Menu pages slide the way the menu reads; deeper screens come closer, and move away again. */
private fun change(from: Screen, to: Screen): ContentTransform {
    if (from.tab >= 0 && to.tab >= 0) {
        val way = if (to.tab > from.tab) 1 else -1
        return (slideInHorizontally(spring(0.88f, 420f)) { it * way / 3 } + fadeIn(tween(200, 40))) togetherWith
            (slideOutHorizontally(spring(1f, 420f)) { -it * way / 3 } + fadeOut(tween(110)))
    }
    if (from is Screen.Play || to is Screen.Play) return fadeIn(tween(200)) togetherWith fadeOut(tween(140))
    val deeper = from.tab >= 0
    return (scaleIn(spring(0.9f, 500f), if (deeper) 0.92f else 1.05f) + fadeIn(tween(180))) togetherWith
        (scaleOut(tween(180), if (deeper) 1.05f else 0.92f) + fadeOut(tween(130)))
}

/** The pressure map stays put while the menu pages change on top of it. */
@Composable
private fun Weather(screen: Screen, tone: Float) {
    val home by animateFloatAsState(if (screen == Screen.Home) 1f else 0f, spring(1f, 120f), label = "home")
    // Fainter behind the charts, where a pressure line could pass for data.
    val strength by animateFloatAsState(
        when (screen) {
            Screen.Home -> 1f
            Screen.Stats -> 0.25f
            else -> 0.55f
        },
        label = "strength",
    )
    val wide = LocalWindowInfo.current.containerSize.let { it.width > it.height }
    AnimatedVisibility(screen.tab >= 0, enter = fadeIn(), exit = fadeOut(tween(250))) {
        val near = if (wide) Offset(0.25f, 0.5f) else Offset(0.5f, 0.42f)
        Isobars(
            { tone / 4f * (0.55f + 0.45f * home) }, LocalPalette.current.ink,
            Modifier.fillMaxSize().graphicsLayer { alpha = strength },
            lerp(Offset(0.95f, 0.08f), near, home),
        )
    }
}
