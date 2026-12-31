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
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
        SharedTransitionLayout(Modifier.fillMaxSize().background(Palette.of(model.homeLevel, dark).ground)) {
            val shared = this
            AnimatedContent(
                model.screen,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                label = "screen",
            ) { screen ->
                CompositionLocalProvider(LocalScopes provides Scopes(shared, this)) {
                    // Home sets its own tone, which follows the finger between levels.
                    if (screen == Screen.Home) HomeScreen(model)
                    else Toned(model.toneOf(screen)) {
                        when (screen) {
                            Screen.Home -> Unit
                            is Screen.Play -> PlayScreen(model, screen.slot)
                            is Screen.Result -> ResultScreen(model, screen.id, screen.fresh)
                            Screen.School -> SchoolScreen(model)
                            is Screen.Learn -> LearnScreen(model, screen.technique)
                            Screen.Stats -> StatsScreen(model)
                            Screen.Options -> OptionsScreen(model)
                        }
                    }
                }
            }
        }
    }
}
