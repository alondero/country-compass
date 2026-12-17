package com.countrycompass.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF0B6E99),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCFE9F6),
    onPrimaryContainer = Color(0xFF00364B),
    secondary = Color(0xFFE07B1A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE2C4),
    onSecondaryContainer = Color(0xFF4A2500),
    tertiary = Color(0xFF3D7A4F),
    background = Color(0xFFF3F7FA),
    onBackground = Color(0xFF15222B),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF15222B),
    surfaceVariant = Color(0xFFE3ECF2),
    onSurfaceVariant = Color(0xFF3F4E58),
    outline = Color(0xFF8A9BA6),
    outlineVariant = Color(0xFFD3DEE6),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF7CCBF0),
    onPrimary = Color(0xFF00364B),
    primaryContainer = Color(0xFF0A4D6B),
    onPrimaryContainer = Color(0xFFCFE9F6),
    secondary = Color(0xFFFFB86B),
    onSecondary = Color(0xFF4A2500),
    secondaryContainer = Color(0xFF6B3A05),
    onSecondaryContainer = Color(0xFFFFE2C4),
    tertiary = Color(0xFF9CD3A8),
    background = Color(0xFF0E1A22),
    onBackground = Color(0xFFE3EDF3),
    surface = Color(0xFF15242E),
    onSurface = Color(0xFFE3EDF3),
    surfaceVariant = Color(0xFF243844),
    onSurfaceVariant = Color(0xFFB9CAD5),
    outline = Color(0xFF6F8491),
    outlineVariant = Color(0xFF33485A),
)

@Composable
fun WorldAtlasTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = Typography(),
        content = content,
    )
}

/** Colours of the map itself, which do not follow the Material roles one-to-one. */
data class MapPalette(
    val ocean: Color,
    val otherLand: Color,
    val border: Color,
    val selected: Color,
    val selectedBorder: Color,
    val label: Color,
    val labelHalo: Color,
    val grid: Color,
    val marker: Color,
    val capital: Color,
    val regions: Map<String, Color>,
) {
    fun regionColor(region: String?): Color = regions[region] ?: otherLand
}

fun mapPalette(dark: Boolean): MapPalette = if (dark) {
    MapPalette(
        ocean = Color(0xFF0F2A3D),
        otherLand = Color(0xFF3B4650),
        border = Color(0xFF0B1B26),
        selected = Color(0xFFFFB300),
        selectedBorder = Color(0xFF4A2E00),
        label = Color(0xFFF2F6F9),
        labelHalo = Color(0xCC0B1B26),
        grid = Color(0x22FFFFFF),
        marker = Color(0xFFFFC857),
        capital = Color(0xFFFF8A65),
        regions = mapOf(
            "Africa" to Color(0xFF9A7B4F),
            "Americas" to Color(0xFF55855C),
            "Asia" to Color(0xFF9A6258),
            "Europe" to Color(0xFF5E6BA3),
            "Oceania" to Color(0xFF4F8A96),
        ),
    )
} else {
    MapPalette(
        ocean = Color(0xFFCDE6F5),
        otherLand = Color(0xFFDCDAD3),
        border = Color(0xFFFFFFFF),
        selected = Color(0xFFFFB300),
        selectedBorder = Color(0xFF5D3A00),
        label = Color(0xFF1B2A33),
        labelHalo = Color(0xE6FFFFFF),
        grid = Color(0x330B6E99),
        marker = Color(0xFFE07B1A),
        capital = Color(0xFFC62828),
        regions = mapOf(
            "Africa" to Color(0xFFF6D9A6),
            "Americas" to Color(0xFFBFE5C2),
            "Asia" to Color(0xFFF7C7BB),
            "Europe" to Color(0xFFCBD5F7),
            "Oceania" to Color(0xFFBCE6EE),
        ),
    )
}
