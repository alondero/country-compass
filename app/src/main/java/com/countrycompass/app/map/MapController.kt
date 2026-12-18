package com.countrycompass.app.map

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/** What part of the world the map is showing. [scale] is pixels per map unit. */
data class Viewport(val centerX: Float, val centerY: Float, val scale: Float)

/**
 * Holds the pan/zoom state of the world map. All maths is in map units (see [EqualEarth]).
 */
class MapController(private val world: WorldGeometry) {
    var viewport by mutableStateOf(Viewport(0f, 0f, 1f))
        private set
    var viewWidth by mutableStateOf(0f)
        private set
    var viewHeight by mutableStateOf(0f)
        private set

    /** The whole world across the width of the view, which is how the map opens. */
    val minScale: Float
        get() {
            if (viewWidth <= 0f || viewHeight <= 0f) return 1f
            return viewWidth / (2f * EqualEarth.MAX_X)
        }

    val maxScale: Float get() = minScale * MAX_ZOOM

    fun onViewSize(width: Float, height: Float) {
        if (width <= 0f || height <= 0f) return
        if (width == viewWidth && height == viewHeight) return
        val first = viewWidth <= 0f
        viewWidth = width
        viewHeight = height
        viewport = if (first) Viewport(0f, 0f, minScale) else clamp(viewport)
    }

    fun clamp(v: Viewport): Viewport {
        if (viewWidth <= 0f) return v
        val s = v.scale.coerceIn(minScale, maxScale)
        val halfW = viewWidth / (2f * s)
        val halfH = viewHeight / (2f * s)
        val cx = if (halfW >= EqualEarth.MAX_X) 0f
        else v.centerX.coerceIn(-EqualEarth.MAX_X + halfW, EqualEarth.MAX_X - halfW)
        val cy = if (halfH >= EqualEarth.MAX_Y) 0f
        else v.centerY.coerceIn(-EqualEarth.MAX_Y + halfH, EqualEarth.MAX_Y - halfH)
        return Viewport(cx, cy, s)
    }

    /** Pan by [pan] pixels and zoom by [zoom] around [focus] (pixels), as a gesture reports it. */
    fun transform(pan: Offset, zoom: Float, focus: Offset) {
        val v = viewport
        val newScale = (v.scale * zoom).coerceIn(minScale, maxScale)
        // [focus] is where the fingers are now and [pan] is how far they moved since the last
        // event, so the map point that was under (focus - pan) has to end up under focus.
        val ux = (focus.x - pan.x - viewWidth / 2f) / v.scale + v.centerX
        val uy = v.centerY - (focus.y - pan.y - viewHeight / 2f) / v.scale
        val nx = ux - (focus.x - viewWidth / 2f) / newScale
        val ny = uy + (focus.y - viewHeight / 2f) / newScale
        viewport = clamp(Viewport(nx, ny, newScale))
    }

    fun zoomBy(factor: Float) = transform(Offset.Zero, factor, Offset(viewWidth / 2f, viewHeight / 2f))

    fun reset() {
        viewport = Viewport(0f, 0f, minScale)
    }

    /** Puts back a viewport saved across a configuration change. */
    fun restore(v: Viewport) {
        viewport = clamp(v)
    }

    fun unitX(px: Float): Float = (px - viewWidth / 2f) / viewport.scale + viewport.centerX

    /** Map y grows northwards while screen y grows downwards, so the two are mirrored. */
    fun unitY(py: Float): Float = viewport.centerY - (py - viewHeight / 2f) / viewport.scale
    fun screenX(ux: Float): Float = (ux - viewport.centerX) * viewport.scale + viewWidth / 2f
    fun screenY(uy: Float): Float = (viewport.centerY - uy) * viewport.scale + viewHeight / 2f

    /**
     * A viewport that frames [focus] (the shape's bounds by default) with [padding] pixels of
     * margin on every side.
     */
    fun frame(
        shape: MapShape,
        padding: Float,
        maxZoom: Float = 14f,
        focus: android.graphics.RectF = shape.bounds,
    ): Viewport {
        val bw = focus.width().coerceAtLeast(1e-5f)
        val bh = focus.height().coerceAtLeast(1e-5f)
        val sx = (viewWidth - 2f * padding) / bw
        val sy = (viewHeight - 2f * padding) / bh
        val s = min(sx, sy).coerceIn(minScale, min(maxScale, minScale * maxZoom))
        return clamp(Viewport(focus.centerX(), focus.centerY(), s))
    }

    suspend fun flyTo(target: Viewport) {
        val from = viewport
        val to = clamp(target)
        if (from == to) return
        Animatable(0f).animateTo(1f, tween(durationMillis = 650, easing = FastOutSlowInEasing)) {
            val t = value
            val scale = exp(ln(from.scale) + (ln(to.scale) - ln(from.scale)) * t)
            viewport = clamp(
                Viewport(
                    centerX = from.centerX + (to.centerX - from.centerX) * t,
                    centerY = from.centerY + (to.centerY - from.centerY) * t,
                    scale = scale,
                ),
            )
        }
    }

    /**
     * The country under a screen point: first by outline, then (for countries too small to
     * see) by the nearest marker within [markerRadiusPx].
     */
    fun hitTest(x: Float, y: Float, markerRadiusPx: Float): String? =
        hitTest(world, x, y, markerRadiusPx)

    /** The selectable shape on [activeWorld] under a screen point. */
    fun hitTest(activeWorld: WorldGeometry, x: Float, y: Float, markerRadiusPx: Float): String? {
        if (viewWidth <= 0f) return null
        val ux = unitX(x)
        val uy = unitY(y)
        activeWorld.shapeAt(ux, uy)?.let { return it.code }
        val r = markerRadiusPx / viewport.scale
        var best: MapShape? = null
        var bestD = r * r
        for (shape in activeWorld.covered) {
            val dx = shape.labelX - ux
            val dy = shape.labelY - uy
            val d = dx * dx + dy * dy
            if (d <= bestD) {
                bestD = d
                best = shape
            }
        }
        return best?.code
    }

    companion object {
        const val MAX_ZOOM = 60f
    }
}
