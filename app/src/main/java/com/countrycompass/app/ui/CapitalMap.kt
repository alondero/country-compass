package com.countrycompass.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.countrycompass.app.data.Country
import com.countrycompass.app.map.MapShape
import com.countrycompass.app.map.woundRings
import com.countrycompass.app.map.WorldGeometry
import com.countrycompass.app.ui.theme.mapPalette
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private class LocalShape(
    val path: Path,
    val bounds: Rect,
    val capitalX: Float,
    val capitalY: Float,
)

/**
 * Builds the country's outline in a local flat projection centred on its capital.
 *
 * Longitudes are unwrapped around the capital so countries that straddle the antimeridian
 * (Fiji, Kiribati, Russia) stay in one piece. If the capital sits inside the country's largest
 * landmass, far-away overseas territories are left out so the capital's region is not squashed
 * into a corner by a distant island.
 */
private fun buildLocalShape(country: Country, shape: MapShape): LocalShape? {
    val coord = country.capitalCoord ?: return null
    val refLon = coord[1]
    val refLat = coord[0]
    val cosLat = cos(Math.toRadians(refLat.coerceIn(-70.0, 70.0))).toFloat()

    fun unwrap(lon: Float): Float = lon + 360f * ((refLon - lon) / 360f).roundToInt()

    val chosen = shape.ringsNear(refLon, refLat)
    if (chosen.isEmpty()) return null

    val local = chosen.map { ring ->
        FloatArray(ring.size) { i -> if (i % 2 == 0) unwrap(ring[i]) * cosLat else -ring[i] }
    }
    var l = Float.MAX_VALUE
    var t = Float.MAX_VALUE
    var r = -Float.MAX_VALUE
    var b = -Float.MAX_VALUE
    for (ring in local) {
        for (i in ring.indices step 2) {
            l = min(l, ring[i]); r = max(r, ring[i])
            t = min(t, ring[i + 1]); b = max(b, ring[i + 1])
        }
    }
    // Wound like the world map, so overlapping outlines of one country do not cancel out.
    val path = Path()
    path.fillType = PathFillType.NonZero
    for (ring in woundRings(local)) {
        path.moveTo(ring[0], ring[1])
        for (i in 2 until ring.size step 2) path.lineTo(ring[i], ring[i + 1])
        path.close()
    }
    return LocalShape(path, Rect(l, t, r, b), refLon.toFloat() * cosLat, -refLat.toFloat())
}

/**
 * A small map of the country with its capital marked, so a reader can see where the city sits.
 */
@Composable
fun CapitalMap(
    country: Country,
    world: WorldGeometry,
    modifier: Modifier = Modifier,
) {
    val palette = mapPalette(isSystemInDarkTheme())
    val shape = world.byCode[country.code]
    val local = remember(country.code, shape) { shape?.let { buildLocalShape(country, it) } }
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val labelStyle = remember(palette, country.code) {
        TextStyle(fontSize = 13.sp, color = palette.label, fontWeight = FontWeight.SemiBold)
    }
    val haloStyle = remember(palette, country.code) {
        labelStyle.copy(color = palette.labelHalo, drawStyle = Stroke(width = 3f))
    }
    val pad = with(density) { 22.dp.toPx() }
    val pin = with(density) { 6.dp.toPx() }
    val borderW = with(density) { 1.5.dp.toPx() }

    Canvas(modifier.clip(RoundedCornerShape(16.dp)).background(palette.ocean)) {
        if (local == null) {
            drawCircle(palette.marker, radius = pin, center = center)
            return@Canvas
        }
        val bw = local.bounds.width.coerceAtLeast(1e-4f)
        val bh = local.bounds.height.coerceAtLeast(1e-4f)
        val s = min((size.width - 2 * pad) / bw, (size.height - 2 * pad) / bh)
        val cx = (local.bounds.left + local.bounds.right) / 2f
        val cy = (local.bounds.top + local.bounds.bottom) / 2f

        withTransform({
            translate(size.width / 2f - cx * s, size.height / 2f - cy * s)
            scale(s, s, Offset.Zero)
        }) {
            drawPath(local.path, color = palette.regionColor(country.region))
            drawPath(local.path, color = palette.border, style = Stroke(width = borderW / s))
        }

        // If the capital lies outside the drawn outline (tiny islands), keep the pin on screen.
        val px = ((local.capitalX - cx) * s + size.width / 2f).coerceIn(pad, size.width - pad)
        val py = ((local.capitalY - cy) * s + size.height / 2f).coerceIn(pad, size.height - pad)
        drawCircle(palette.labelHalo, radius = pin * 1.6f, center = Offset(px, py))
        drawCircle(palette.capital, radius = pin, center = Offset(px, py))
        drawCircle(palette.labelHalo, radius = pin * 0.4f, center = Offset(px, py))

        if (country.capital.isNotBlank()) {
            val fill = measurer.measure(AnnotatedString(country.capital), labelStyle)
            val halo = measurer.measure(AnnotatedString(country.capital), haloStyle)
            // Prefer the right of the pin, then the left; if the name fits on neither side
            // (long names in a narrow card) put it above or below the pin instead.
            val gap = pin * 2f
            var x = px + gap
            var y = py - fill.size.height / 2f
            if (x + fill.size.width > size.width - 4f) x = px - gap - fill.size.width
            if (x < 4f) {
                x = (px - fill.size.width / 2f).coerceIn(4f, (size.width - fill.size.width - 4f).coerceAtLeast(4f))
                y = if (py - gap - fill.size.height >= 4f) py - gap - fill.size.height else py + gap
            }
            y = y.coerceIn(4f, (size.height - fill.size.height - 4f).coerceAtLeast(4f))
            val topLeft = Offset(x, y)
            drawText(halo, topLeft = topLeft)
            drawText(fill, topLeft = topLeft)
        }
    }
}
