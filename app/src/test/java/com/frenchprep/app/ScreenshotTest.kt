package com.frenchprep.app

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders screens to app/build/shots (PNG files). Only runs with -Pshots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xxhdpi")
class ScreenshotTest {
    private fun shoot(name: String, dark: Boolean = false, screen: (App) -> Screen) {
        assumeTrue(System.getProperty("shots") != null)
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        val store = Store(ctx)
        VoicePack.init(ctx)
        val app = App(Content.load(ctx), store, Speech(ctx, store))
        val s = screen(app)
        if (s != Screen.Home) app.go(s)
        captureRoboImage("build/shots/$name${if (dark) "-dark" else ""}.png") {
            AppTheme(dark) {
                CompositionLocalProvider(LocalApp provides app) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { ScreenContent(s) }
                }
            }
        }
    }

    @Test fun home() = shoot("home") { Screen.Home }
    @Test @Config(qualifiers = "w393dp-h2300dp-xxhdpi") fun homeTall() = shoot("home-tall") { Screen.Home }
    @Test fun homeDark() = shoot("home", dark = true) { Screen.Home }
    @Test fun decks() = shoot("decks") { Screen.Decks }
    @Test fun review() = shoot("review") { Screen.Review("B1–B2: Health & body", mode = 0, all = true) }
    @Test fun reviewMcq() = shoot("review-mcq") { Screen.Review("B1–B2: Health & body", mode = 1, all = true) }
    @Test fun lessons() = shoot("lessons") { Screen.Lessons }
    @Test fun lesson() = shoot("lesson") { Screen.LessonView(it.content.lessons[3]) }
    @Test fun quiz() = shoot("quiz") { quizScreen(it.content.quizzes[2]) }
    @Test fun listening() = shoot("listening") { val p = it.content.listening[1]; Screen.QuizRun(p.title, p.id, p) }
    @Test fun progress() = shoot("progress") { Screen.Progress }
    @Test fun verbs() = shoot("verbs") { Screen.Verbs }
    @Test fun voices() = shoot("voices", dark = true) { Screen.Voices }
}
