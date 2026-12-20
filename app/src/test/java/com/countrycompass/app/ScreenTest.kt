package com.countrycompass.app

import android.app.Activity
import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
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
import com.countrycompass.app.ui.AtlasApp
import com.countrycompass.app.ui.AtlasViewModel
import com.countrycompass.app.ui.CapitalMap
import com.countrycompass.app.ui.DetailScreen
import com.countrycompass.app.ui.FlagsScreen
import com.countrycompass.app.ui.MapScreen
import com.countrycompass.app.ui.theme.WorldAtlasTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    private fun density(): Float =
        ApplicationProvider.getApplicationContext<Context>().resources.displayMetrics.density

    private fun assertWidthAtMost(interaction: androidx.compose.ui.test.SemanticsNodeInteraction, dp: Int) {
        val px = interaction.fetchSemanticsNode().boundsInRoot.width
        assertTrue("width $px px is more than $dp dp", px <= dp * density())
    }

    private fun assertHeightAtMost(interaction: androidx.compose.ui.test.SemanticsNodeInteraction, dp: Int) {
        val px = interaction.fetchSemanticsNode().boundsInRoot.height
        assertTrue("height $px px is more than $dp dp", px <= dp * density())
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun tabletLandscapeFlagsGridIsDenser() {
        val a = activity()
        a.setContent { WorldAtlasTheme { FlagsScreen(data = data, onOpenCountry = {}) } }
        settle()
        // Nine flags fit on the first row, so the ninth country sits beside the first.
        val first = compose.onNodeWithText("Afghanistan").fetchSemanticsNode().boundsInRoot
        val ninth = compose.onNodeWithText("Australia").fetchSemanticsNode().boundsInRoot
        assertEquals(first.top, ninth.top)
        assertWidthAtMost(compose.onNodeWithText("Afghanistan"), 140)
        shot(a, "tablet_flags")
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun tabletLandscapeDetailKeepsFlagAndTabsOnScreen() {
        val a = activity()
        val france = data.byCode.getValue("FRA")
        a.setContent {
            WorldAtlasTheme { DetailScreen(country = france, data = data, onBack = {}, onOpenCountry = {}) }
        }
        settle()
        assertWidthAtMost(compose.onNodeWithContentDescription("Flag of France"), 560)
        assertHeightAtMost(compose.onNodeWithContentDescription("Flag of France"), 400)
        compose.onNodeWithText("Flag story").assertIsDisplayed()
        shot(a, "tablet_detail")
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun tabletLandscapeMapControlsStayCompact() {
        val a = activity()
        a.setContent { WorldAtlasTheme { MapScreen(data = data, onOpenCountry = {}) } }
        settle()
        assertWidthAtMost(compose.onNodeWithTag("timeline_slider"), 740)
        shot(a, "tablet_map")
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun tabletLandscapeUsesNavigationRail() {
        val a = activity()
        val vm = AtlasViewModel(ApplicationProvider.getApplicationContext<Application>())
        a.setContent { WorldAtlasTheme { AtlasApp(vm) } }
        for (attempt in 0 until 20) {
            settle()
            if (compose.onAllNodesWithText("Map").fetchSemanticsNodes().isNotEmpty()) break
        }
        compose.onNodeWithTag("nav_rail").assertExists()
        compose.onNodeWithTag("nav_bar").assertDoesNotExist()
        shot(a, "tablet_app")
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun tabletLandscapeKeepsNavHostAndFlagsStateAcrossDetail() {
        val a = activity()
        val vm = AtlasViewModel(ApplicationProvider.getApplicationContext<Application>())
        a.setContent { WorldAtlasTheme { AtlasApp(vm) } }
        for (attempt in 0 until 20) {
            settle()
            if (compose.onAllNodesWithText("Map").fetchSemanticsNodes().isNotEmpty()) break
        }
        compose.onNodeWithText("Flags").performClick()
        settle()
        compose.onNodeWithText("Search flags, countries or capitals").performTextInput("Fra")
        settle()
        compose.onNodeWithText("1 country").assertExists()

        compose.onNodeWithText("France").performClick()
        settle()
        compose.onNodeWithText("Flag story").assertIsDisplayed()

        compose.onNodeWithContentDescription("Back").performClick()
        settle()
        compose.onNodeWithText("1 country").assertExists()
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
    fun mapTimelineShowsHistoryAndOpensFormerCountries() {
        val a = activity()
        var opened: String? = null
        a.setContent {
            WorldAtlasTheme { MapScreen(data = data, onOpenCountry = { opened = it }) }
        }
        settle()
        compose.onNodeWithTag("timeline_slider").assertExists()
        compose.onAllNodesWithText("Today").assertCountEquals(2)

        // 1900 is the first stop, and 1960 is the seventh stop on the slider (index 6).
        compose.onNodeWithTag("timeline_slider").performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }
        settle()
        compose.onNodeWithText("Borders and names in 1900").assertExists()
        shot(a, "map_1900")

        compose.onNodeWithTag("timeline_slider").performSemanticsAction(SemanticsActions.SetProgress) { it(6f) }
        settle()
        compose.onNodeWithText("Borders and names in 1960").assertExists()
        shot(a, "map_1960")

        compose.onNodeWithText("Search for a country").performTextInput("Soviet Union")
        settle()
        compose.onAllNodesWithText("Soviet Union")[1].performClick()
        settleFrames()
        compose.onNodeWithText("Explore").assertIsDisplayed()
        compose.onNodeWithText("Capital: Moscow", substring = true).assertExists()
        shot(a, "map_1960_ussr")

        // Moving past the Soviet Union's existence clears the stale selection.
        compose.onNodeWithTag("timeline_slider").performSemanticsAction(SemanticsActions.SetProgress) { it(7f) }
        settle()
        compose.onNodeWithText("Borders and names in 1994").assertExists()
        compose.onAllNodesWithText("Explore").assertCountEquals(0)
        compose.onNodeWithTag("timeline_slider").performSemanticsAction(SemanticsActions.SetProgress) { it(6f) }
        settle()
        compose.onNodeWithText("Search for a country").performTextInput("Soviet Union")
        settle()
        compose.onAllNodesWithText("Soviet Union")[1].performClick()
        settleFrames()
        compose.onNodeWithText("Explore").assertIsDisplayed()

        compose.onNodeWithText("Explore").performClick()
        settle()
        assertEquals("SUN", opened)
    }

    @Test
    fun detailScreenShowsFormerCountryPage() {
        val a = activity()
        val yugoslavia = data.historicalByCode.getValue("YUG")
        a.setContent {
            WorldAtlasTheme {
                DetailScreen(country = yugoslavia, data = data, onBack = {}, onOpenCountry = {})
            }
        }
        settle()
        compose.onNodeWithText("What the flag meant").assertExists()
        shot(a, "detail_yugoslavia_flag")

        compose.onNodeWithText("Country").performClick()
        settle()
        compose.onNodeWithText("Key facts").assertExists()
        compose.onNodeWithText("Where the capital is").assertExists()
        compose.onNodeWithText("How the country formed").assertExists()
        shot(a, "detail_yugoslavia_country")
        compose.onNodeWithText("Where the capital is").performScrollTo()
        settle()
        shot(a, "detail_yugoslavia_capital")

        compose.onNodeWithText("Trivia").performClick()
        settle()
        compose.onNodeWithText("Did you know?").assertExists()
        shot(a, "detail_yugoslavia_trivia")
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
    fun historicalCapitalMapRenders() {
        val a = activity()
        val yugoslavia = data.historicalByCode.getValue("YUG")
        a.setContent {
            WorldAtlasTheme {
                CapitalMap(
                    country = yugoslavia,
                    world = data.worldForCountry(yugoslavia.code),
                    modifier = Modifier.fillMaxWidth().height(300.dp),
                )
            }
        }
        settle()
        shot(a, "capital_map_yugoslavia")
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
