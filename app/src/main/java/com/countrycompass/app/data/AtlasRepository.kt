package com.countrycompass.app.data

import android.content.res.AssetManager
import com.countrycompass.app.map.MapDecoder
import com.countrycompass.app.map.WorldGeometry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/** The map, labels and selectable outlines at one point on the history slider. */
data class MapSnapshot(
    val year: Int,
    val label: String,
    val isCurrent: Boolean,
    val world: WorldGeometry,
    val names: Map<String, String>,
)

class AtlasData(
    val countries: List<Country>,
    val byCode: Map<String, Country>,
    val world: WorldGeometry,
    val credits: CreditsFile = CreditsFile(),
    val historicalCountries: List<Country> = emptyList(),
    val historicalByCode: Map<String, Country> = emptyMap(),
    val snapshots: List<MapSnapshot> = listOf(
        MapSnapshot(
            year = 0,
            label = "Today",
            isCurrent = true,
            world = world,
            names = countries.associate { it.code to it.name },
        ),
    ),
) {
    val regions: List<String> = listOf("Africa", "Americas", "Asia", "Europe", "Oceania")

    /** Today's country by code (used by the flag grid and map shortcuts). */
    fun country(code: String?): Country? = code?.let { byCode[it] }

    /** Today's countries and former states alike. */
    fun anyCountry(code: String?): Country? = code?.let { byCode[it] ?: historicalByCode[it] }

    /** Where a country's outline lives: today's map, or the last map on which a former state existed. */
    fun worldForCountry(code: String): WorldGeometry {
        if (byCode.containsKey(code)) return world
        return snapshots.lastOrNull { !it.isCurrent && it.world.byCode.containsKey(code) }?.world ?: world
    }
}

object AtlasRepository {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    suspend fun load(assets: AssetManager): AtlasData = withContext(Dispatchers.IO) {
        val text = assets.open("countries.json").bufferedReader().use { it.readText() }
        val file = json.decodeFromString(CountryFile.serializer(), text)
        require(file.countries.isNotEmpty()) { "countries.json is empty" }
        val world = MapDecoder.decode(assets.open("map.bin").use { it.readBytes() })
        val credits = try {
            val text = assets.open("credits.json").bufferedReader().use { it.readText() }
            json.decodeFromString(CreditsFile.serializer(), text)
        } catch (e: Exception) {
            CreditsFile()
        }
        val historical = try {
            val text = assets.open("historical.json").bufferedReader().use { it.readText() }
            json.decodeFromString(HistoricalFile.serializer(), text)
        } catch (e: Exception) {
            HistoricalFile()
        }
        val currentNames = file.countries.associate { it.code to it.name }
        val snapshots = historical.snapshots.mapNotNull { s ->
            if (s.current) {
                MapSnapshot(
                    year = s.year,
                    label = s.label.ifBlank { "Today" },
                    isCurrent = true,
                    world = world,
                    names = currentNames,
                )
            } else {
                val geometry = MapDecoder.decode(assets.open(s.map).use { it.readBytes() })
                MapSnapshot(
                    year = s.year,
                    label = s.label.ifBlank { s.year.toString() },
                    isCurrent = false,
                    world = geometry,
                    names = s.names,
                )
            }
        }.let { list ->
            if (list.any { it.isCurrent }) list
            else list + MapSnapshot(0, "Today", true, world, currentNames)
        }
        AtlasData(
            countries = file.countries,
            byCode = file.countries.associateBy { it.code },
            world = world,
            credits = credits,
            historicalCountries = historical.countries,
            historicalByCode = historical.countries.associateBy { it.code },
            snapshots = snapshots,
        )
    }
}
