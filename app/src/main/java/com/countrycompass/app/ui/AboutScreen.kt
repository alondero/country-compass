package com.countrycompass.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.countrycompass.app.data.AtlasData
import com.countrycompass.app.data.CreditEntry
import com.countrycompass.app.data.ImageCredit

private val TIPS = listOf(
    "Map: drag to move, pinch or double-tap to zoom, tap a country, then tap Explore.",
    "Time slider: drag the year bar at the bottom of the map from 1900 to today to see borders and names change. Former countries such as the Soviet Union, Yugoslavia and East Germany open their own pages too.",
    "Flags: search by country or capital, or filter by region.",
    "Flag story: every flag the country has used and why it changed, plus what today's flag means. Tap a flag to see it larger.",
    "Country: key facts, where the capital is, neighbours you can tap, and how the country formed.",
    "Everything works offline: all of the text, maps and flags are stored on the phone.",
    "Updates: when the app starts it checks GitHub for a newer version, downloads it and opens Android's installer for you to confirm.",
)

@Composable
fun AboutScreen(data: AtlasData, modifier: Modifier = Modifier) {
    val credits = data.credits
    val uriHandler = LocalUriHandler.current
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 840.dp).fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text("Country Compass", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "An atlas for exploring the countries of the world: how their flags changed, how they " +
                        "formed, and what makes each one worth knowing about.",
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            item { SectionTitle("How to use it") }
            items(TIPS) { tip ->
                Row(verticalAlignment = Alignment.Top) {
                    Text("•", style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.width(8.dp))
                    Text(tip, style = MaterialTheme.typography.bodyMedium)
                }
            }
            item { SectionTitle("Where the information comes from") }
            items(credits.text) { entry -> SourceCard(entry) { uriHandler.openUri(entry.url) } }
            if (credits.images.isNotEmpty()) {
                item {
                    SectionTitle("Historical flag images")
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "${credits.images.size} images from Wikimedia Commons, each listed here with its " +
                            "author and licence. Tap one to open its page on Commons.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(credits.images, key = { it.file }) { image ->
                    ImageCreditRow(image) { uriHandler.openUri(image.url) }
                }
            }
        }
    }
}

@Composable
private fun SourceCard(entry: CreditEntry, onOpen: () -> Unit) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(entry.title, style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(4.dp))
            Text(entry.detail, style = MaterialTheme.typography.bodyMedium)
            if (entry.url.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    entry.url,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    textDecoration = TextDecoration.Underline,
                    modifier = Modifier.clickable(onClick = onOpen),
                )
            }
        }
    }
}

@Composable
private fun ImageCreditRow(image: ImageCredit, onOpen: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AssetImage(
            path = image.file,
            contentDescription = image.title,
            modifier = Modifier.size(64.dp, 44.dp).clip(RoundedCornerShape(6.dp)),
            reqWidth = 160,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(image.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
            Text(
                "${image.author} · ${image.licence}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
            )
        }
    }
}
