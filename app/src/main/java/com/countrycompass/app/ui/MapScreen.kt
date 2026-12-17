package com.countrycompass.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.countrycompass.app.data.AtlasData
import com.countrycompass.app.data.Country
import com.countrycompass.app.map.EqualEarth
import com.countrycompass.app.map.MapController
import com.countrycompass.app.map.Viewport
import com.countrycompass.app.ui.theme.mapPalette
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
fun MapScreen(
    data: AtlasData,
    onOpenCountry: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    // The viewport survives rotation; the controller itself is rebuilt around the loaded map.
    val controller = rememberSaveable(
        data,
        saver = listSaver(
            save = { listOf(it.viewport.centerX, it.viewport.centerY, it.viewport.scale) },
            restore = { saved ->
                MapController(data.world).apply { restore(Viewport(saved[0], saved[1], saved[2])) }
            },
        ),
    ) { MapController(data.world) }
    val palette = mapPalette(isSystemInDarkTheme())
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var interacted by rememberSaveable { mutableStateOf(false) }
    var flyJob by remember { mutableStateOf<Job?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var region by rememberSaveable { mutableStateOf<String?>(null) }

    val names = remember(data) { data.countries.associate { it.code to it.name } }
    val regions = remember(data) { data.countries.associate { it.code to it.region } }
    val capitals = remember(data) {
        data.countries.mapNotNull { c ->
            val coord = c.capitalCoord ?: return@mapNotNull null
            val xy = FloatArray(2)
            EqualEarth.project(coord[1], coord[0], xy, 0)
            c.code to CapitalMarker(c.capital, xy[0], xy[1])
        }.toMap()
    }
    val matches = remember(query, data) {
        val q = query.trim()
        if (q.isEmpty()) emptyList()
        else data.countries
            .filter { it.name.startsWith(q, ignoreCase = true) || it.name.contains(q, ignoreCase = true) }
            .sortedBy { if (it.name.startsWith(q, ignoreCase = true)) 0 else 1 }
            .take(6)
    }
    val selectedCountry: Country? = data.country(selected)

    fun focusCountry(country: Country) {
        selected = country.code
        query = ""
        focusManager.clearFocus()
        val shape = data.world.byCode[country.code] ?: return
        val bottomPad = with(density) { 150.dp.toPx() }
        // Frame the country's main landmass, not its overseas territories on the far side of
        // the world, so looking a country up actually zooms in on it.
        val coord = country.capitalCoord
        val focus = if (coord != null) shape.focusBounds(coord[1], coord[0]) else shape.bounds
        flyJob?.cancel()
        flyJob = scope.launch { controller.flyTo(controller.frame(shape, bottomPad / 2f, focus = focus)) }
    }

    Box(modifier.fillMaxSize().background(palette.ocean)) {
        WorldMapView(
            world = data.world,
            names = names,
            regions = regions,
            capitals = capitals,
            palette = palette,
            controller = controller,
            selected = selected,
            dimRegion = region,
            onTap = { code -> selected = code },
            onInteract = {
                interacted = true
                flyJob?.cancel() // a finger on the map wins over an animation in flight
            },
            topInsetPx = with(density) { 132.dp.toPx() },
        )

        Column(
            Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Surface(shape = RoundedCornerShape(28.dp), tonalElevation = 4.dp, shadowElevation = 4.dp) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Search for a country") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        matches.firstOrNull()?.let { focusCountry(it) }
                    }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    ),
                )
            }

            if (matches.isNotEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    shape = RoundedCornerShape(18.dp),
                    tonalElevation = 4.dp,
                    shadowElevation = 4.dp,
                ) {
                    Column(Modifier.padding(vertical = 6.dp)) {
                        matches.forEach { c ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { focusCountry(c) }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AssetImage(c.flag, null, Modifier.size(40.dp, 27.dp).clip(RoundedCornerShape(4.dp)))
                                Spacer(Modifier.width(12.dp))
                                Text(c.name, style = MaterialTheme.typography.bodyLarge)
                                Spacer(Modifier.weight(1f))
                                Text(
                                    c.region,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = region == null,
                    onClick = { region = null },
                    label = { Text("All") },
                )
                data.regions.forEach { r ->
                    FilterChip(
                        selected = region == r,
                        onClick = { region = if (region == r) null else r },
                        label = { Text(r) },
                    )
                }
            }
        }

        Column(
            Modifier
                .align(Alignment.TopEnd)
                .padding(top = 150.dp, end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MapButton(Icons.Default.Add, "Zoom in") { controller.zoomBy(1.8f) }
            MapButton(Icons.Default.Remove, "Zoom out") { controller.zoomBy(1f / 1.8f) }
            MapButton(Icons.Default.Public, "Show the whole world") { controller.reset() }
        }

        AnimatedVisibility(
            visible = !interacted && selectedCountry == null,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                tonalElevation = 3.dp,
                shadowElevation = 3.dp,
                modifier = Modifier.padding(16.dp),
            ) {
                Text(
                    "Drag to move · pinch to zoom · tap a country",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
        }

        AnimatedVisibility(
            visible = selectedCountry != null,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            selectedCountry?.let { c ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    shape = RoundedCornerShape(20.dp),
                    tonalElevation = 6.dp,
                    shadowElevation = 6.dp,
                ) {
                    Row(
                        Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AssetImage(
                            c.flag,
                            "Flag of ${c.name}",
                            Modifier.size(84.dp, 56.dp).clip(RoundedCornerShape(8.dp)),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                c.name,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                summaryLine(c),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = { onOpenCountry(c.code) }) { Text("Explore") }
                    }
                }
            }
        }
    }
}

private fun summaryLine(c: Country): String {
    val parts = mutableListOf<String>()
    if (c.capital.isNotBlank()) parts += "Capital: ${c.capital}"
    if (c.population != null) parts += "${formatPopulation(c.population)} people"
    return parts.joinToString(" · ")
}

@Composable
private fun MapButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        tonalElevation = 4.dp,
        shadowElevation = 4.dp,
        modifier = Modifier.size(44.dp),
    ) {
        IconButton(onClick = onClick) {
            Icon(icon, contentDescription = description)
        }
    }
}
