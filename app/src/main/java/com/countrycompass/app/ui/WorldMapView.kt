package com.countrycompass.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.countrycompass.app.map.EqualEarth
import com.countrycompass.app.map.MapController
import com.countrycompass.app.map.MapShape
import com.countrycompass.app.map.WorldGeometry
import com.countrycompass.app.ui.theme.MapPalette
import kotlin.math.max
import kotlin.math.min

/** Where a country's capital sits on the map, in projected map units. */
data class CapitalMarker(val name: String, val x: Float, val y: Float)

private class TextCache {
    private val map = HashMap<String, TextLayoutResult>()
    fun get(key: String, build: () -> TextLayoutResult): TextLayoutResult = map.getOrPut(key, build)
}

private fun gridPath(): Path {
    val p = Path()
    val pt = FloatArray(2)
    for (lon in -180..180 step 30) {
        var first = true
        var lat = -84
        while (lat <= 84) {
            EqualEarth.project(lon.toDouble(), lat.toDouble(), pt, 0)
            if (first) p.moveTo(pt[0], pt[1]) else p.lineTo(pt[0], pt[1])
            first = false
            lat += 4
        }
    }
    for (lat in -60..60 step 30) {
        var first = true
        var lon = -180
        while (lon <= 180) {
            EqualEarth.project(lon.toDouble(), lat.toDouble(), pt, 0)
            if (first) p.moveTo(pt[0], pt[1]) else p.lineTo(pt[0], pt[1])
            first = false
            lon += 4
        }
    }
    return p
}

private fun android.graphics.RectF.intersectsView(left: Float, top: Float, right: Float, bottom: Float): Boolean =
    this.right >= left && this.left <= right && this.bottom >= top && this.top <= bottom

/**
 * The interactive world map: drag to pan, pinch or double-tap to zoom, tap a country to select it.
 *
 * @param dimRegion when set, countries outside that region are drawn in the neutral land colour.
 */
@Composable
fun WorldMapView(
    world: WorldGeometry,
    names: Map<String, String>,
    regions: Map<String, String>,
    capitals: Map<String, CapitalMarker>,
    palette: MapPalette,
    controller: MapController,
    selected: String?,
    dimRegion: String?,
    onTap: (String?) -> Unit,
    onInteract: () -> Unit = {},
    topInsetPx: Float = 0f,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val measurer: TextMeasurer = rememberTextMeasurer()
    val textCache = remember(palette) { TextCache() }
    val grid = remember { gridPath() }
    val px1 = with(density) { 1.dp.toPx() }
    val px2 = with(density) { 2.dp.toPx() }
    val markerRadius = with(density) { 3.dp.toPx() }
    val tapRadius = with(density) { 18.dp.toPx() }
    val minLabelW = with(density) { 52.dp.toPx() }
    val minLabelH = with(density) { 20.dp.toPx() }
    val markerBelow = with(density) { 10.dp.toPx() }
    val capitalMinW = with(density) { 110.dp.toPx() }
    val labelSlack = with(density) { 16.dp.toPx() }

    val labelStyle = remember(palette) {
        TextStyle(fontSize = 12.sp, color = palette.label, fontWeight = FontWeight.Medium)
    }
    val haloStyle = remember(palette) {
        labelStyle.copy(color = palette.labelHalo, drawStyle = Stroke(width = 3f))
    }
    val capitalStyle = remember(palette) {
        TextStyle(fontSize = 10.sp, color = palette.capital, fontWeight = FontWeight.SemiBold)
    }
    val capitalHaloStyle = remember(palette) {
        capitalStyle.copy(color = palette.labelHalo, drawStyle = Stroke(width = 3f))
    }

    Canvas(
        modifier
            .fillMaxSize()
            .onSizeChanged { controller.onViewSize(it.width.toFloat(), it.height.toFloat()) }
            .pointerInput(world) {
                detectTapGestures(
                    onTap = { p ->
                        onInteract()
                        onTap(controller.hitTest(world, p.x, p.y, tapRadius))
                    },
                    onDoubleTap = { p ->
                        onInteract()
                        controller.transform(Offset.Zero, 2f, p)
                    },
                )
            }
            .pointerInput(world) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    onInteract()
                    controller.transform(pan, zoom, centroid)
                }
            },
    ) {
        val v = controller.viewport
        val s = v.scale
        val tx = size.width / 2f - v.centerX * s
        val margin = 64f
        // The visible area in map units (top of the screen is the northern edge).
        val viewLeft = controller.unitX(-margin)
        val viewRight = controller.unitX(size.width + margin)
        val viewMinY = min(controller.unitY(-margin), controller.unitY(size.height + margin))
        val viewMaxY = max(controller.unitY(-margin), controller.unitY(size.height + margin))

        drawRect(palette.ocean)

        withTransform({
            // Map y grows northwards, screen y grows downwards: flip the y axis.
            translate(tx, size.height / 2f + v.centerY * s)
            scale(s, -s, Offset.Zero)
        }) {
            drawPath(grid, color = palette.grid, style = Stroke(width = px1 / s))
            val border = Stroke(width = px1 / s)
            for (shape in world.others) {
                if (!shape.bounds.intersectsView(viewLeft, viewMinY, viewRight, viewMaxY)) continue
                drawPath(shape.path, color = palette.otherLand)
                drawPath(shape.path, color = palette.border, style = border)
            }
            for (shape in world.covered) {
                if (!shape.bounds.intersectsView(viewLeft, viewMinY, viewRight, viewMaxY)) continue
                val muted = dimRegion != null && regions[shape.code] != dimRegion
                val color = if (muted) palette.otherLand else palette.regionColor(regions[shape.code])
                drawPath(shape.path, color = color)
                drawPath(shape.path, color = palette.border, style = border)
            }
            val sel: MapShape? = selected?.let { world.byCode[it] }
            if (sel != null) {
                drawPath(sel.path, color = palette.selected)
                drawPath(sel.path, color = palette.selectedBorder, style = Stroke(width = px2 / s))
            }
        }

        // Text that must not be covered: the search bar and region chips sit over the top of the map.
        val placed = mutableListOf<Rect>()
        if (topInsetPx > 0f) placed += Rect(0f, 0f, size.width, topInsetPx)

        // Capital cities appear once the map is zoomed in far enough for them to be legible.
        // Their dots go in first, so that country names are drawn over them.
        val capitalLabels = mutableListOf<Pair<CapitalMarker, Offset>>()
        if (s >= controller.minScale * 4f) {
            for (shape in world.covered) {
                val cap = capitals[shape.code] ?: continue
                if (shape.bounds.width() * s < capitalMinW) continue
                val x = controller.screenX(cap.x)
                val y = controller.screenY(cap.y)
                if (x < -50 || x > size.width + 50 || y < -50 || y > size.height + 50) continue
                drawCircle(palette.labelHalo, radius = markerRadius * 1.1f, center = Offset(x, y))
                drawCircle(palette.capital, radius = markerRadius * 0.7f, center = Offset(x, y))
                capitalLabels += cap to Offset(x, y)
            }
        }

        // Country names, biggest countries first; a name is skipped when it would overlap one
        // that is already placed, so the map stays readable at every zoom level.
        val labelCandidates = world.shapes
            .filter { names.containsKey(it.code) }
            .sortedByDescending { it.bounds.width() * it.bounds.height() }
        for (shape in labelCandidates) {
            val w = shape.bounds.width() * s
            val h = shape.bounds.height() * s
            val cx = controller.screenX(shape.labelX)
            val cy = controller.screenY(shape.labelY)
            if (cx < -120 || cx > size.width + 120 || cy < -60 || cy > size.height + 60) continue
            val name = names[shape.code]
            var labelled = false
            if (name != null && w >= minLabelW && h >= minLabelH) {
                val fill = textCache.get("l|" + name) { measurer.measure(AnnotatedString(name), labelStyle) }
                if (fill.size.width <= w * 1.3f + labelSlack) {
                    val topLeft = Offset(cx - fill.size.width / 2f, cy - fill.size.height / 2f)
                    val rect = Rect(topLeft, Size(fill.size.width.toFloat(), fill.size.height.toFloat()))
                    if (placed.none { it.overlaps(rect) }) {
                        placed += rect
                        val halo = textCache.get("h|" + name) { measurer.measure(AnnotatedString(name), haloStyle) }
                        drawText(halo, topLeft = topLeft)
                        drawText(fill, topLeft = topLeft)
                        labelled = true
                    }
                }
            }
            if (shape.covered && !labelled && max(w, h) < markerBelow) {
                // Too small to draw or label: show a dot so the country can still be found and tapped.
                drawCircle(palette.labelHalo, radius = markerRadius * 1.4f, center = Offset(cx, cy))
                drawCircle(palette.marker, radius = markerRadius, center = Offset(cx, cy))
            }
        }

        // Capital names last, and only where they do not collide with a country name.
        for ((cap, at) in capitalLabels) {
            val fill = textCache.get("cap|" + cap.name) { measurer.measure(AnnotatedString(cap.name), capitalStyle) }
            val topLeft = Offset(at.x + markerRadius * 1.4f, at.y - fill.size.height / 2f)
            val rect = Rect(topLeft, Size(fill.size.width.toFloat(), fill.size.height.toFloat()))
            if (placed.none { it.overlaps(rect) }) {
                placed += rect
                val halo = textCache.get("caph|" + cap.name) { measurer.measure(AnnotatedString(cap.name), capitalHaloStyle) }
                drawText(halo, topLeft = topLeft)
                drawText(fill, topLeft = topLeft)
            }
        }
    }
}
