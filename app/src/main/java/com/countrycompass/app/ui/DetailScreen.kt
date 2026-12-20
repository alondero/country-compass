package com.countrycompass.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.countrycompass.app.data.AtlasData
import com.countrycompass.app.data.Country
import com.countrycompass.app.data.FlagElement
import com.countrycompass.app.data.TimelineEntry

private val TABS = listOf("Flag story", "Country", "Trivia")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(
    country: Country,
    data: AtlasData,
    onBack: () -> Unit,
    onOpenCountry: (String) -> Unit,
) {
    var tab by rememberSaveable(country.code) { mutableStateOf(0) }
    var zoomed by remember { mutableStateOf<String?>(null) }
    val expanded = isExpandedLayout()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(country.name) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Box(
            Modifier.padding(padding).fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                Modifier
                    .widthIn(max = if (expanded) 960.dp else 760.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
            ) {
                if (expanded) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AssetImage(
                            path = country.flag,
                            contentDescription = "Flag of ${country.name}",
                            modifier = Modifier
                                .width(360.dp)
                                .aspectRatio(3f / 2f)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { zoomed = country.flag },
                            reqWidth = 640,
                        )
                        CountryHeading(country, Modifier.weight(1f))
                    }
                } else {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        AssetImage(
                            path = country.flag,
                            contentDescription = "Flag of ${country.name}",
                            modifier = Modifier
                                .widthIn(max = 520.dp)
                                .fillMaxWidth()
                                .aspectRatio(3f / 2f)
                                .clickable { zoomed = country.flag },
                            reqWidth = 640,
                        )
                    }
                    CountryHeading(
                        country,
                        Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    )
                }

                TabRow(selectedTabIndex = tab) {
                    TABS.forEachIndexed { index, title ->
                        Tab(
                            selected = tab == index,
                            onClick = { tab = index },
                            text = { Text(title) },
                        )
                    }
                }

                when (tab) {
                    0 -> FlagStoryTab(country, expanded) { zoomed = it }
                    1 -> CountryTab(country, data, onOpenCountry, expanded) { zoomed = it }
                    else -> TriviaTab(country)
                }
                Spacer(Modifier.height(32.dp))
            }
        }
    }

    zoomed?.let { path ->
        FlagDialog(path = path, title = country.name, onDismiss = { zoomed = null })
    }
}

@Composable
private fun CountryHeading(country: Country, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(country.name, style = MaterialTheme.typography.headlineMedium)
        if (country.officialName.isNotBlank() && country.officialName != country.name) {
            Text(
                country.officialName,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (country.region.isNotBlank()) {
                AssistChip(onClick = {}, label = { Text(country.region) })
            }
            if (country.subregion.isNotBlank()) {
                AssistChip(onClick = {}, label = { Text(country.subregion) })
            }
            if (country.period.isNotBlank()) {
                AssistChip(onClick = {}, label = { Text(country.period) })
            }
        }
    }
}

@Composable
private fun FlagStoryTab(country: Country, wide: Boolean, onZoom: (String) -> Unit) {
    val story = country.flagStory
    Column(
        Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (story.summary.isNotBlank()) {
            Text(story.summary, style = MaterialTheme.typography.bodyLarge)
        }
        if (story.timeline.isEmpty()) {
            EmptyContent("The story of this flag is on its way.")
            return@Column
        }
        SectionTitle("How the flag changed")
        story.timeline.forEachIndexed { index, entry ->
            TimelineRow(year = entry.year, isLast = index == story.timeline.lastIndex) {
                FlagEntryCard(entry, onZoom, wide)
            }
        }
        if (story.meaning.elements.isNotEmpty()) {
            SectionTitle(if (country.isHistorical) "What the flag meant" else "What today's flag means")
            if (story.meaning.intro.isNotBlank()) {
                Text(story.meaning.intro, style = MaterialTheme.typography.bodyLarge)
            }
            story.meaning.elements.forEach { MeaningRow(it) }
        }
    }
}

@Composable
private fun FlagEntryCard(entry: TimelineEntry, onZoom: (String) -> Unit, wide: Boolean) {
    val isCurrent = entry.image == "current"
    val path = if (isCurrent) "" else entry.image
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (wide && !isCurrent) {
            Row(
                Modifier.padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalAlignment = Alignment.Top,
            ) {
                AssetImage(
                    path = path,
                    contentDescription = entry.title,
                    modifier = Modifier
                        .width(300.dp)
                        .aspectRatio(3f / 2f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onZoom(path) },
                    reqWidth = 400,
                )
                EntryText(entry, Modifier.weight(1f))
            }
        } else {
            Column(Modifier.padding(12.dp)) {
                if (!isCurrent) {
                    AssetImage(
                        path = path,
                        contentDescription = entry.title,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(3f / 2f)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onZoom(path) },
                        reqWidth = 330,
                    )
                    Spacer(Modifier.height(10.dp))
                }
                EntryText(entry)
            }
        }
    }
}

@Composable
private fun EntryText(entry: TimelineEntry, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(entry.title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(entry.story, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun MeaningRow(element: FlagElement) {
    val swatch = swatchFor(element.part)
    Row(verticalAlignment = Alignment.Top) {
        Box(
            Modifier
                .padding(top = 4.dp)
                .size(18.dp)
                .clip(CircleShape)
                .background(swatch ?: MaterialTheme.colorScheme.primary)
                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
        )
        Spacer(Modifier.width(12.dp))
        Column {
            Text(element.part, style = MaterialTheme.typography.titleSmall)
            Text(element.meaning, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun CountryTab(
    country: Country,
    data: AtlasData,
    onOpenCountry: (String) -> Unit,
    wide: Boolean,
    onZoom: (String) -> Unit,
) {
    Column(
        Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionTitle("Key facts")
        val capitals = (listOf(country.capital) + country.otherCapitals).filter { it.isNotBlank() }
        val population = buildString {
            append(formatPopulation(country.population))
            if (country.population != null && country.population > 0) {
                append("\n")
                append(formatCount(country.population))
                country.populationYear?.let { append(" ($it)") }
            }
        }
        val currency = buildString {
            val c = country.currency
            if (c.name.isBlank()) append("Unknown") else {
                if (c.symbol.isNotBlank()) append("${c.symbol} ")
                append(c.name)
                if (c.code.isNotBlank()) append(" (${c.code})")
            }
            country.otherCurrencies.forEach { o ->
                append("\n")
                if (o.symbol.isNotBlank()) append("${o.symbol} ")
                append(o.name)
            }
        }
        val area = buildString {
            append(formatArea(country.areaKm2))
            formatDensity(country.population, country.areaKm2)?.let { append("\n$it") }
        }
        val facts = listOf(
            "Capital" to capitals.joinToString("\n").ifBlank { "Unknown" },
            "Population" to population,
            "Currency" to currency,
            "Area" to area,
            "Languages" to country.languages.joinToString(", ").ifBlank { "Unknown" },
            "Region" to listOf(country.region, country.subregion).filter { it.isNotBlank() }.joinToString("\n"),
        )
        val columns = if (wide) 3 else 2
        facts.chunked(columns).forEach { row ->
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                row.forEach { (label, value) ->
                    FactTile(label, value, Modifier.weight(1f).fillMaxHeight())
                }
                repeat(columns - row.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }

        if (country.capital.isNotBlank()) {
            SectionTitle("Where the capital is")
            CapitalMap(
                country,
                data.worldForCountry(country.code),
                Modifier.fillMaxWidth().height(if (wide) 280.dp else 220.dp),
            )
            if (country.capitalNote.isNotBlank()) {
                Text(country.capitalNote, style = MaterialTheme.typography.bodyLarge)
            }
            if (country.otherCapitals.isNotEmpty()) {
                Text(
                    "${country.name} also has other capitals: ${country.otherCapitals.joinToString(", ")}.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        val neighbours = country.neighbours.mapNotNull { data.anyCountry(it) }
        if (neighbours.isNotEmpty()) {
            SectionTitle(if (neighbours.size == 1) "Neighbour" else "Neighbours")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(neighbours, key = { it.code }) { n ->
                    Column(
                        Modifier
                            .width(96.dp)
                            .clickable { onOpenCountry(n.code) },
                    ) {
                        AssetImage(
                            path = n.flag,
                            contentDescription = "Flag of ${n.name}",
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(60.dp)
                                .clip(RoundedCornerShape(8.dp)),
                            reqWidth = 200,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            n.name,
                            style = MaterialTheme.typography.labelMedium,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        if (country.formation.summary.isNotBlank() || country.formation.moments.isNotEmpty()) {
            SectionTitle("How the country formed")
            if (country.formation.summary.isNotBlank()) {
                Text(country.formation.summary, style = MaterialTheme.typography.bodyLarge)
            }
            country.formation.moments.forEachIndexed { index, moment ->
                TimelineRow(year = moment.year, isLast = index == country.formation.moments.lastIndex) {
                    Text(moment.event, style = MaterialTheme.typography.bodyMedium)
                }
            }
        } else {
            EmptyContent("The story of how this country formed is on its way.")
        }
    }
}

@Composable
private fun TriviaTab(country: Country) {
    Column(
        Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (country.trivia.isEmpty()) {
            EmptyContent("Trivia for this country is on its way.")
            return@Column
        }
        SectionTitle("Did you know?")
        country.trivia.forEach { fact ->
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
                    Icon(
                        Icons.Default.Lightbulb,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        fact,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
        }
    }
}

@Composable
private fun FactTile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Text(value, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(top = 6.dp),
    )
}

@Composable
private fun EmptyContent(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** A dot and a line down to the next entry: the visual spine of both timelines. */
@Composable
private fun TimelineRow(year: String, isLast: Boolean, content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Column(
            Modifier.width(24.dp).fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .padding(top = 5.dp)
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
            if (!isLast) {
                Box(
                    Modifier
                        .width(2.dp)
                        .weight(1f)
                        .background(MaterialTheme.colorScheme.outlineVariant),
                )
            }
        }
        Column(Modifier.weight(1f).padding(start = 8.dp, bottom = 20.dp)) {
            Text(
                year,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(6.dp))
            content()
        }
    }
}

@Composable
private fun FlagDialog(path: String, title: String, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(16.dp)) {
                AssetImage(
                    path = path,
                    contentDescription = "Flag of $title",
                    modifier = Modifier.fillMaxWidth().aspectRatio(3f / 2f),
                    reqWidth = 640,
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
            }
        }
    }
}
