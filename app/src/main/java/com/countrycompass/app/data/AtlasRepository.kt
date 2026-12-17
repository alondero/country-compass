package com.countrycompass.app.data

import android.content.res.AssetManager
import com.countrycompass.app.map.MapDecoder
import com.countrycompass.app.map.WorldGeometry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

class AtlasData(
    val countries: List<Country>,
    val byCode: Map<String, Country>,
    val world: WorldGeometry,
    val credits: CreditsFile = CreditsFile(),
) {
    val regions: List<String> = listOf("Africa", "Americas", "Asia", "Europe", "Oceania")

    fun country(code: String?): Country? = code?.let { byCode[it] }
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
        AtlasData(
            countries = file.countries,
            byCode = file.countries.associateBy { it.code },
            world = world,
            credits = credits,
        )
    }
}
