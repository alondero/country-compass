package com.countrycompass.app.data

import kotlinx.serialization.Serializable

@Serializable
data class Currency(
    val code: String = "",
    val name: String = "",
    val symbol: String = "",
)

@Serializable
data class FlagElement(
    val part: String = "",
    val meaning: String = "",
)

@Serializable
data class TimelineEntry(
    val year: String = "",
    val title: String = "",
    val image: String = "",
    val story: String = "",
)

@Serializable
data class FlagMeaning(
    val intro: String = "",
    val elements: List<FlagElement> = emptyList(),
)

@Serializable
data class FlagStory(
    val summary: String = "",
    val timeline: List<TimelineEntry> = emptyList(),
    val meaning: FlagMeaning = FlagMeaning(),
)

@Serializable
data class Moment(
    val year: String = "",
    val event: String = "",
)

@Serializable
data class Formation(
    val summary: String = "",
    val moments: List<Moment> = emptyList(),
)

@Serializable
data class Country(
    val code: String,
    val name: String,
    val officialName: String = "",
    val region: String = "",
    val subregion: String = "",
    val capital: String = "",
    val otherCapitals: List<String> = emptyList(),
    val capitalCoord: List<Double>? = null,
    val capitalNote: String = "",
    val population: Long? = null,
    val populationYear: Int? = null,
    val areaKm2: Double? = null,
    val currency: Currency = Currency(),
    val otherCurrencies: List<Currency> = emptyList(),
    val languages: List<String> = emptyList(),
    val neighbours: List<String> = emptyList(),
    val flag: String = "",
    val flagStory: FlagStory = FlagStory(),
    val formation: Formation = Formation(),
    val trivia: List<String> = emptyList(),
    /** The years a former state existed, such as "1922–1991". Blank for today's countries. */
    val period: String = "",
) {
    val hasContent: Boolean
        get() = flagStory.timeline.isNotEmpty() || formation.summary.isNotEmpty() || trivia.isNotEmpty()

    val isHistorical: Boolean get() = period.isNotBlank()
}

@Serializable
data class CreditEntry(
    val title: String = "",
    val detail: String = "",
    val url: String = "",
)

@Serializable
data class ImageCredit(
    val country: String = "",
    val file: String = "",
    val title: String = "",
    val author: String = "",
    val licence: String = "",
    val url: String = "",
)

@Serializable
data class CreditsFile(
    val text: List<CreditEntry> = emptyList(),
    val images: List<ImageCredit> = emptyList(),
)

@Serializable
data class CountryFile(
    val version: Int = 1,
    val countries: List<Country> = emptyList(),
)

/** One point on the map's history slider. */
@Serializable
data class HistoricalSnapshot(
    val year: Int = 0,
    val label: String = "",
    val map: String = "",
    val names: Map<String, String> = emptyMap(),
    val current: Boolean = false,
)

@Serializable
data class HistoricalFile(
    val version: Int = 1,
    val snapshots: List<HistoricalSnapshot> = emptyList(),
    val countries: List<Country> = emptyList(),
)
