package com.countrycompass.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import android.graphics.RectF
import com.countrycompass.app.data.AtlasData
import com.countrycompass.app.data.AtlasRepository
import com.countrycompass.app.map.EqualEarth
import com.countrycompass.app.map.MapController
import com.countrycompass.app.map.MapShape
import com.countrycompass.app.ui.formatArea
import com.countrycompass.app.ui.formatPopulation
import com.countrycompass.app.ui.swatchFor
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.math.cos

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AtlasDataTest {

    private val assets = ApplicationProvider.getApplicationContext<Context>().assets
    private val data: AtlasData = runBlocking { AtlasRepository.load(assets) }

    @Test
    fun loadsEveryCountryWithItsKeyFacts() {
        assertEquals(195, data.countries.size)
        assertEquals(195, data.byCode.size)
        val names = data.countries.map { it.name.lowercase() }
        assertEquals("countries are sorted by name", names.sorted(), names)

        data.countries.forEach { c ->
            assertTrue("${c.code} has no capital", c.capital.isNotBlank())
            assertTrue("${c.code} has no population", (c.population ?: 0) > 0)
            assertTrue("${c.code} has no currency", c.currency.name.isNotBlank())
            assertTrue("${c.code} has no region", c.region.isNotBlank())
            assertTrue("${c.code} flag asset is missing", assetExists(c.flag))
            assertTrue("${c.code} has no capital coordinates", c.capitalCoord?.size == 2)
        }
    }

    @Test
    fun everyHistoryImageIsBundled() {
        var images = 0
        data.countries.forEach { c ->
            c.flagStory.timeline.forEach { entry ->
                if (entry.image == "current") return@forEach
                assertTrue("${c.code}: ${entry.image} is missing", assetExists(entry.image))
                images++
            }
        }
        assertTrue("expected the flag timelines to use history images", images > 300)
    }

    @Test
    fun everyHistoryImageIsCredited() {
        val bundled = mutableSetOf<String>()
        data.countries.forEach { c ->
            c.flagStory.timeline.forEach { if (it.image != "current") bundled += it.image }
        }
        data.historicalCountries.forEach { c ->
            bundled += c.flag
            c.flagStory.timeline.forEach { if (it.image != "current") bundled += it.image }
        }
        val credited = data.credits.images.map { it.file }.toSet()
        assertTrue("every bundled history image is credited", credited.containsAll(bundled))
        assertTrue("every credited history image is bundled", data.credits.images.all { assetExists(it.file) })
        assertTrue("source credits are present", data.credits.text.size >= 4)
        data.credits.images.forEach {
            assertTrue("${it.file} has no licence", it.licence.isNotBlank())
            assertTrue("${it.file} has no author", it.author.isNotBlank())
        }
    }

    @Test
    fun mapCoversEveryCountryAndNothingElse() {
        val mapCodes = data.world.covered.map { it.code }.toSet()
        assertEquals(data.byCode.keys, mapCodes)
        assertTrue("other territories exist for context", data.world.others.isNotEmpty())
    }

    @Test
    fun historicalSnapshotsRunFrom1900ToToday() {
        val snapshots = data.snapshots
        assertTrue("expected several historical snapshots", snapshots.size >= 5)
        val dated = snapshots.filter { !it.isCurrent }
        assertEquals(1900, dated.first().year)
        assertEquals(dated.map { it.year }.sorted(), dated.map { it.year })
        assertEquals(listOf(1900, 1914, 1920, 1930, 1938, 1945, 1960, 1994, 2000, 2010), dated.map { it.year })
        assertEquals("Today", snapshots.last().label)
        assertTrue("the current day is the final slider stop", snapshots.last().isCurrent)
        snapshots.forEach { s ->
            assertTrue("${s.label} has selectable countries", s.world.covered.isNotEmpty())
            s.world.covered.forEach { shape ->
                assertNotNull("${s.label} has no page for ${shape.code}", data.anyCountry(shape.code))
            }
        }
        assertEquals("today's snapshot is today's map", data.world.covered.map { it.code }.toSet(), snapshots.last().world.covered.map { it.code }.toSet())
    }

    @Test
    fun historicalBordersHitFormerStates() {
        fun tap(year: Int, lon: Double, lat: Double): String? {
            val snapshot = data.snapshots.first { it.year == year }
            val controller = MapController(snapshot.world)
            controller.onViewSize(1920f, 1080f)
            controller.reset()
            val xy = FloatArray(2)
            EqualEarth.project(lon, lat, xy, 0)
            return controller.hitTest(snapshot.world, controller.screenX(xy[0]), controller.screenY(xy[1]), 20f)
        }
        assertEquals("DDR", tap(1960, 13.405, 52.52))   // East Berlin
        assertEquals("FRG", tap(1960, 7.0982, 50.7374)) // Bonn
        assertEquals("SUN", tap(1960, 37.6173, 55.7558)) // Moscow
        assertEquals("YUG", tap(1960, 20.4489, 44.7866)) // Belgrade
        assertEquals("CSK", tap(1960, 14.4378, 50.0755)) // Prague
        assertEquals("AUH", tap(1914, 16.3738, 48.2082)) // Vienna
        assertEquals("OTT", tap(1914, 32.8541, 39.9334)) // central Anatolia
        assertEquals("RUE", tap(1914, 30.3351, 59.9343)) // Saint Petersburg
        assertEquals("DEU", tap(2010, 13.405, 52.52))
        assertEquals("RUS", tap(2010, 37.6173, 55.7558))
        assertEquals("CZE", tap(1994, 14.4378, 50.0755))
    }

    @Test
    fun overlappingOutlinesOfOneCountryDoNotCancelEachOther() {
        // A country can be drawn by several source outlines. Filled with the even-odd rule, the
        // overlap counted as "not the country", so two overlapping outlines cut each other away
        // and a repeated outline made the whole country disappear.
        fun square(x0: Float, y0: Float, x1: Float, y1: Float) =
            floatArrayOf(x0, y0, x1, y0, x1, y1, x0, y1)

        fun shape(rings: List<FloatArray>) = MapShape(
            code = "TST",
            covered = true,
            rings = rings,
            lonLat = emptyList(),
            bounds = RectF(0f, 0f, 3f, 3f),
            labelX = 0.5f,
            labelY = 1.5f,
        )

        val overlapping = shape(
            listOf(
                square(0f, 0f, 2f, 2f),
                square(1f, 1f, 3f, 3f),
                square(0.2f, 0.2f, 0.6f, 0.6f), // a hole inside the first outline
            ),
        )
        assertTrue("the overlap belongs to the country", overlapping.contains(1.5f, 1.5f))
        assertTrue("so does the rest of the first outline", overlapping.contains(0.9f, 1.9f))
        assertFalse("a hole is still not the country", overlapping.contains(0.4f, 0.4f))
        assertFalse("and neither is the sea", overlapping.contains(2.5f, 0.5f))

        val repeated = shape(listOf(square(0f, 0f, 2f, 2f), square(0f, 0f, 2f, 2f)))
        assertTrue("an outline drawn twice is still the country", repeated.contains(1f, 1f))
    }

    @Test
    fun historicalCountriesThatOverlapThemselvesStayOnTheMap() {
        fun tap(year: Int, lon: Double, lat: Double): String? {
            val world = data.snapshots.first { it.year == year }.world
            val xy = FloatArray(2)
            EqualEarth.project(lon, lat, xy, 0)
            return world.shapeAt(xy[0], xy[1])?.code
        }
        // 1920: the USSR is drawn by three overlapping outlines.
        assertEquals("SUN", tap(1920, 37.6173, 55.7558)) // Moscow
        assertEquals("SUN", tap(1920, 60.60, 56.84)) // Yekaterinburg
        // 1938: Qatar's outline is repeated in the source data.
        assertEquals("QAT", tap(1938, 51.53, 25.29)) // Doha
        // 1994 to 2010: Switzerland's outline is a sliver in the source data and Turkey's name
        // was not in the alias list, so both were missing from these stops.
        assertEquals("CHE", tap(1994, 7.45, 46.95)) // Bern
        assertEquals("CHE", tap(2010, 7.45, 46.95))
        assertEquals("TUR", tap(1994, 32.85, 39.93)) // Ankara
        // Holes still cut: Lesotho stays outside South Africa.
        assertEquals("LSO", tap(1960, 28.23, -29.61)) // Maseru
    }

    @Test
    fun landTheDatasetLeavesUnnamedIsStillDrawn() {
        // In 1900 the dataset draws the African landmass as a single unnamed feature, which the
        // builder used to drop, so the continent was missing from the map.
        val world = data.snapshots.first { it.year == 1900 }.world
        val xy = FloatArray(2)
        EqualEarth.project(17.45, 5.98, xy, 0)
        assertTrue("central Africa is drawn in 1900", world.shapes.any { it.contains(xy[0], xy[1]) })
    }

    @Test
    fun formerCountriesHaveFullDetailPages() {
        assertEquals(setOf("AUH", "OTT", "RUE", "CSK", "SUN", "YUG", "DDR", "FRG"), data.historicalByCode.keys)
        data.historicalCountries.forEach { c ->
            assertTrue("${c.code} is marked historical", c.isHistorical)
            assertTrue("${c.code} has no capital", c.capital.isNotBlank())
            assertTrue("${c.code} has no capital coordinates", c.capitalCoord?.size == 2)
            assertTrue("${c.code} has no population", (c.population ?: 0) > 0)
            assertTrue("${c.code} has no currency", c.currency.name.isNotBlank())
            assertTrue("${c.code} has no region", c.region.isNotBlank())
            assertTrue("${c.code} has no flag asset", assetExists(c.flag))
            assertTrue("${c.code} flag timeline has ${c.flagStory.timeline.size} entries", c.flagStory.timeline.size in 3..9)
            c.flagStory.timeline.forEach { entry ->
                if (entry.image != "current") assertTrue("${c.code}: ${entry.image} is missing", assetExists(entry.image))
            }
            assertTrue("${c.code} has no flag meaning", c.flagStory.meaning.elements.size >= 2)
            assertTrue("${c.code} has no formation story", c.formation.summary.length > 100)
            assertTrue("${c.code} has too few formation moments", c.formation.moments.size >= 3)
            assertTrue("${c.code} has too little trivia", c.trivia.size >= 4)
            assertNotNull("${c.code} has no historical map outline", data.worldForCountry(c.code).byCode[c.code])
        }
    }

    @Test
    fun projectionKeepsTheWorldBoundedAndSymmetric() {
        val origin = FloatArray(2)
        EqualEarth.project(0.0, 0.0, origin, 0)
        assertEquals(0f, origin[0], 1e-6f)
        assertEquals(0f, origin[1], 1e-6f)

        val east = FloatArray(2)
        val west = FloatArray(2)
        EqualEarth.project(180.0, 0.0, east, 0)
        EqualEarth.project(-180.0, 0.0, west, 0)
        assertEquals(EqualEarth.MAX_X, east[0], 1e-3f)
        assertEquals(-EqualEarth.MAX_X, west[0], 1e-3f)

        val north = FloatArray(2)
        val south = FloatArray(2)
        EqualEarth.project(0.0, 90.0, north, 0)
        EqualEarth.project(0.0, -90.0, south, 0)
        assertEquals(EqualEarth.MAX_Y, north[1], 1e-3f)
        assertEquals(-EqualEarth.MAX_Y, south[1], 1e-3f)

        // equal-area: a 1° x 1° cell at the equator and an equal-area cell at 50° (which is
        // narrower in longitude by cos 50°) must project to the same area on the map.
        fun patchArea(lat: Double): Float {
            val step = 1.0 / cos(Math.toRadians(lat))
            val a = FloatArray(2); val b = FloatArray(2); val c = FloatArray(2)
            EqualEarth.project(10.0, lat, a, 0)
            EqualEarth.project(10.0 + step, lat, b, 0)
            EqualEarth.project(10.0, lat + 1.0, c, 0)
            return abs((b[0] - a[0]) * (c[1] - a[1]))
        }
        val equator = patchArea(0.0)
        val mid = patchArea(50.0)
        assertTrue("area ratio $mid / $equator", abs(mid / equator - 1f) < 0.03f)
    }

    @Test
    fun tappingACountryFindsIt() {
        val controller = MapController(data.world)
        controller.onViewSize(1080f, 1920f)
        controller.reset()
        fun tap(lon: Double, lat: Double): String? {
            val xy = FloatArray(2)
            EqualEarth.project(lon, lat, xy, 0)
            return controller.hitTest(controller.screenX(xy[0]), controller.screenY(xy[1]), 20f)
        }
        assertEquals("FRA", tap(2.5, 46.5))
        assertEquals("BRA", tap(-52.0, -10.0))
        assertEquals("JPN", tap(138.0, 36.0))
        assertEquals("AUS", tap(134.0, -25.0))
        assertEquals(null, tap(-30.0, -20.0)) // mid-Atlantic
        // enclaves are not swallowed by the country around them
        assertEquals("LSO", tap(28.6, -29.6))
        assertEquals("ZAF", tap(24.0, -31.0))
        assertEquals("SMR", tap(12.4578, 43.9424))
        assertEquals("ITA", tap(12.5, 42.5))
    }

    @Test
    fun framingACountryCentresItInTheView() {
        // A landscape view: in portrait the world is exactly as tall as the screen at minimum
        // zoom, so there is nothing to centre vertically.
        val controller = MapController(data.world)
        controller.onViewSize(1920f, 1080f)
        val france = data.world.byCode.getValue("FRA")
        val target = controller.frame(france, 80f)
        assertEquals(france.bounds.centerX(), target.centerX, 1e-4f)
        assertEquals(france.bounds.centerY(), target.centerY, 1e-4f)
        val v = target
        assertTrue(v.scale >= controller.minScale)
        assertTrue(v.scale <= controller.maxScale)
        // a small country is zoomed in further than a big one
        val lux = data.world.byCode.getValue("LUX")
        assertTrue(controller.frame(lux, 80f).scale > v.scale)
    }

    /** A frame clock that hands out frames as fast as they are asked for. */
    private class TestFrameClock : androidx.compose.runtime.MonotonicFrameClock {
        private var nanos = 0L
        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
            nanos += 16_000_000L
            return onFrame(nanos)
        }
    }

    @Test
    fun flyingToACountryEndsExactlyOnItsTarget() {
        val controller = MapController(data.world)
        controller.onViewSize(1920f, 1080f)
        val france = data.world.byCode.getValue("FRA")
        val target = controller.frame(france, 80f)
        runBlocking(TestFrameClock()) { controller.flyTo(target) }
        val v = controller.viewport
        assertEquals(target.centerX, v.centerX, 1e-3f)
        assertEquals(target.centerY, v.centerY, 1e-3f)
        assertEquals(target.scale, v.scale, 1e-2f)
        // and it really moved: France now fills a good part of the view
        val w = france.bounds.width() * v.scale
        assertTrue("France is ${w}px wide", w > 300f)
    }

    @Test
    fun northIsUp() {
        val controller = MapController(data.world)
        controller.onViewSize(1080f, 1920f)
        controller.reset()
        val paris = FloatArray(2)
        val canberra = FloatArray(2)
        EqualEarth.project(2.35, 48.86, paris, 0)
        EqualEarth.project(149.13, -35.28, canberra, 0)
        // Paris is in the northern hemisphere, so it must sit higher on the screen
        assertTrue(controller.screenY(paris[1]) < controller.screenY(canberra[1]))
        assertTrue(controller.screenX(paris[0]) < controller.screenX(canberra[0]))
        // and tapping where Paris is drawn finds France
        assertEquals("FRA", controller.hitTest(controller.screenX(paris[0]), controller.screenY(paris[1]), 20f))
        // a point in the Atlantic south of the equator lands in the ocean
        val ocean = FloatArray(2)
        EqualEarth.project(-30.0, -20.0, ocean, 0)
        assertEquals(null, controller.hitTest(controller.screenX(ocean[0]), controller.screenY(ocean[1]), 20f))
        // Dragging moves the map with the finger: the point at the centre of the screen ends up
        // 100 px to the right after a 100 px drag to the right.
        controller.zoomBy(4f)
        val before = controller.viewport
        controller.transform(androidx.compose.ui.geometry.Offset(100f, 0f), 1f, androidx.compose.ui.geometry.Offset(540f, 960f))
        assertEquals(100f, controller.screenX(before.centerX) - 540f, 0.5f)
        // and dragging down moves the map down, which means the view centre travels north
        controller.transform(androidx.compose.ui.geometry.Offset(0f, 300f), 1f, androidx.compose.ui.geometry.Offset(540f, 960f))
        assertTrue(controller.viewport.centerY > before.centerY)
        // zooming about a point keeps the map point under that point where it is
        val anchorX = controller.unitX(200f)
        val anchorY = controller.unitY(700f)
        controller.transform(androidx.compose.ui.geometry.Offset.Zero, 2f, androidx.compose.ui.geometry.Offset(200f, 700f))
        assertEquals(200f, controller.screenX(anchorX), 0.5f)
        assertEquals(700f, controller.screenY(anchorY), 0.5f)
    }

    @Test
    fun lookingUpACountryFramesItsMainLandmass() {
        fun focus(code: String): android.graphics.RectF {
            val c = data.byCode.getValue(code)
            val coord = c.capitalCoord!!
            return data.world.byCode.getValue(code).focusBounds(coord[1], coord[0])
        }
        // France without French Guiana, Réunion and the Caribbean islands
        val france = focus("FRA")
        assertTrue("France focus is ${france.width()} x ${france.height()}", france.width() < 0.4f && france.height() < 0.35f)
        assertTrue(france.width() < data.world.byCode.getValue("FRA").bounds.width() / 3f)
        // the United States without Alaska, Hawaii and the Aleutians
        val usa = focus("USA")
        assertTrue("USA focus is ${usa.width()}", usa.width() < 1.3f)
        // Russia's mainland (the part west of the antimeridian)
        val russia = focus("RUS")
        assertTrue("Russia focus is ${russia.width()}", russia.width() < 2.2f)
        // a capital that is not on the largest landmass still shows the whole country
        val indonesia = data.world.byCode.getValue("IDN")
        assertEquals(indonesia.bounds.width(), focus("IDN").width(), 1e-4f)
        // and framing that landmass zooms in much further than framing the whole bounding box
        val controller = MapController(data.world)
        controller.onViewSize(1080f, 2400f)
        val shape = data.world.byCode.getValue("FRA")
        val whole = controller.frame(shape, 80f)
        val mainland = controller.frame(shape, 80f, focus = france)
        assertTrue("${mainland.scale} vs ${whole.scale}", mainland.scale > whole.scale * 3f)
    }

    @Test
    fun panAndZoomStayInsideTheWorld() {
        val controller = MapController(data.world)
        controller.onViewSize(1080f, 1920f)
        controller.reset()
        assertEquals(controller.minScale, controller.viewport.scale, 1e-3f)
        controller.zoomBy(1000f)
        assertEquals(controller.maxScale, controller.viewport.scale, 1e-3f)
        controller.transform(androidx.compose.ui.geometry.Offset(1e7f, 1e7f), 1f, androidx.compose.ui.geometry.Offset.Zero)
        val v = controller.viewport
        assertTrue(abs(v.centerX) <= EqualEarth.MAX_X)
        assertTrue(abs(v.centerY) <= EqualEarth.MAX_Y)
    }

    @Test
    fun capitalCitiesSitInsideTheirCountry() {
        val outside = mutableListOf<String>()
        data.countries.forEach { c ->
            val coord = c.capitalCoord ?: return@forEach
            val xy = FloatArray(2)
            EqualEarth.project(coord[1], coord[0], xy, 0)
            val hit = data.world.shapeAt(xy[0], xy[1])?.code
            if (hit != c.code) outside += "${c.code}(${c.capital})->${hit ?: "sea"}"
        }
        // Nassau sits on an island that a 1:50m world map does not draw; its pin stays at the true
        // position, in the sea beside it. Coastal capitals are moved onto the outline by
        // tools/build_map.py, so anything else here is a data error.
        val allowed = setOf("BHS", "KIR")
        val unexpected = outside.filter { it.substringBefore("(") !in allowed }
        assertTrue("capitals outside their country: $unexpected", unexpected.isEmpty())
    }

    @Test
    fun numberFormattingIsReadable() {
        assertEquals("68.6 million", formatPopulation(68_605_616))
        assertEquals("9.70 million", formatPopulation(9_700_000))
        assertEquals("1.40 billion", formatPopulation(1_400_000_000))
        assertEquals("949", formatPopulation(949))
        assertEquals("Unknown", formatPopulation(null))
        assertEquals("551,695 km²", formatArea(551695.0))
        assertNotNull(swatchFor("Blue"))
        assertNotNull(swatchFor("White star"))
        assertEquals(null, swatchFor("The star"))
    }

    private fun assetExists(path: String): Boolean = try {
        assets.open(path).use { true }
    } catch (e: Exception) {
        false
    }
}
