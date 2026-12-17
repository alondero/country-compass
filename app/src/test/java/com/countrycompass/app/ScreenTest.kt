package com.countrycompass.app

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.countrycompass.app.data.AtlasData
import com.countrycompass.app.data.AtlasRepository
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.countrycompass.app.ui.AboutScreen
import com.countrycompass.app.ui.CapitalMap
import com.countrycompass.app.ui.DetailScreen
import com.countrycompass.app.ui.FlagsScreen
import com.countrycompass.app.ui.MapScreen
import com.countrycompass.app.ui.theme.WorldAtlasTheme
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Renders the real screens against the real asset bundle and saves screenshots for review. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private lateinit var data: AtlasData

    @Before
    fun load() {
        val assets = ApplicationProvider.getApplicationContext<Context>().assets
        data = runBlocking { AtlasRepository.load(assets) }
    }

    private fun activity(): ComponentActivity =
        Robolectric.buildActivity(ComponentActivity::class.java).setup().get()

    /** Lets image decoding on IO threads and animations finish. */
    private fun settle() {
        repeat(80) {
            compose.waitForIdle()
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(25)
        }
    }

    /** Drives the choreographer by hand so the fly-to animation actually plays. */
    private fun settleFrames() {
        // Frame callbacks only run when Robolectric's scheduler clock moves, and the animation
        // measures progress in real nanoseconds, so both have to advance: sleep, then idle.
        ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
        repeat(90) {
            Thread.sleep(20)
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(20))
        }
        settle()
    }

    private fun shot(activity: Activity, name: String) {
        val view = activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val dir = File("build/screenshots")
        dir.mkdirs()
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun flagsGridListsEveryCountry() {
        val a = activity()
        a.setContent { WorldAtlasTheme { FlagsScreen(data = data, onOpenCountry = {}) } }
        settle()
        compose.onNodeWithText("195 countries").assertExists()
        compose.onNodeWithText("Afghanistan").assertIsDisplayed()
        shot(a, "flags_grid")
    }

    @Test
    fun mapSearchSelectsAndFramesACountry() {
        val a = activity()
        a.setContent { WorldAtlasTheme { MapScreen(data = data, onOpenCountry = {}) } }
        settle()
        shot(a, "map_world")

        compose.onNodeWithText("Search for a country").performTextInput("France")
        settle()
        compose.onAllNodesWithText("France")[1].performClick()
        settleFrames()
        compose.onNodeWithText("Explore").assertIsDisplayed()
        compose.onNodeWithText("Capital: Paris", substring = true).assertExists()
        shot(a, "map_selected")
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-night-xxhdpi")
    fun mapInDarkTheme() {
        val a = activity()
        a.setContent { WorldAtlasTheme { MapScreen(data = data, onOpenCountry = {}) } }
        settle()
        shot(a, "map_dark")
    }

    @Test
    fun capitalMapsShowTheCapitalInsideTheCountry() {
        val a = activity()
        val codes = listOf("FRA", "JPN", "IDN", "FJI", "RUS", "USA", "GBR", "BHS", "NZL", "CHL", "NOR", "IND")
        a.setContent {
            WorldAtlasTheme {
                Column(Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    codes.chunked(3).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { code ->
                                CapitalMap(
                                    country = data.byCode.getValue(code),
                                    world = data.world,
                                    modifier = Modifier.weight(1f).height(190.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
        settle()
        shot(a, "capital_maps")
    }

    @Test
    fun aboutScreenCreditsEverySource() {
        val a = activity()
        a.setContent { WorldAtlasTheme { AboutScreen(data = data) } }
        settle()
        compose.onNodeWithText("Where the information comes from").assertExists()
        shot(a, "about")
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Historical flag images"))
        settle()
        compose.onNodeWithText("Historical flag images").assertExists()
    }

    @Test
    fun detailScreenShowsFlagStoryFactsAndTrivia() {
        val a = activity()
        val france = data.byCode.getValue("FRA")
        a.setContent {
            WorldAtlasTheme {
                DetailScreen(country = france, data = data, onBack = {}, onOpenCountry = {})
            }
        }
        settle()
        compose.onNodeWithText("How the flag changed").assertExists()
        compose.onNodeWithText("What today's flag means").assertExists()
        shot(a, "detail_flag_story")

        compose.onNodeWithText("Country").performClick()
        settle()
        compose.onNodeWithText("Key facts").assertExists()
        compose.onNodeWithText("Where the capital is").assertExists()
        compose.onNodeWithText("How the country formed").assertExists()
        shot(a, "detail_country")
        compose.onNodeWithText("Where the capital is").performScrollTo()
        settle()
        shot(a, "detail_capital")

        compose.onNodeWithText("Trivia").performClick()
        settle()
        compose.onNodeWithText("Did you know?").assertExists()
        shot(a, "detail_trivia")
    }
}
