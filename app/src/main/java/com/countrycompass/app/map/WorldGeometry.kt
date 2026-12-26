package com.countrycompass.app.map

import android.graphics.RectF
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Signed area of a ring, positive when its points run counter-clockwise. */
private fun ringArea(ring: FloatArray): Float {
    var a = 0f
    var j = ring.size - 2
    for (i in 0 until ring.size step 2) {
        a += ring[j] * ring[i + 1] - ring[i] * ring[j + 1]
        j = i
    }
    return a / 2f
}

/** Centroid of a lon/lat ring (falls back to its first point for degenerate rings). */
private fun ringCentroid(ring: FloatArray): Pair<Float, Float> {
    var cx = 0f
    var cy = 0f
    var a = 0f
    var j = ring.size - 2
    for (i in 0 until ring.size step 2) {
        val f = ring[j] * ring[i + 1] - ring[i] * ring[j + 1]
        cx += (ring[j] + ring[i]) * f
        cy += (ring[j + 1] + ring[i + 1]) * f
        a += f
        j = i
    }
    if (a == 0f) return ring[0] to ring[1]
    return (cx / (3f * a)) to (cy / (3f * a))
}

private fun ringContains(ring: FloatArray, lon: Double, lat: Double): Boolean {
    var inside = false
    var j = ring.size - 2
    val x = lon.toFloat()
    val y = lat.toFloat()
    for (i in 0 until ring.size step 2) {
        val xi = ring[i]
        val yi = ring[i + 1]
        val xj = ring[j]
        val yj = ring[j + 1]
        if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) inside = !inside
        j = i
    }
    return inside
}

private const val EDGE_TOLERANCE = 1e-6f

private fun onEdge(x1: Float, y1: Float, x2: Float, y2: Float, x: Float, y: Float): Boolean {
    if (x < min(x1, x2) - EDGE_TOLERANCE || x > max(x1, x2) + EDGE_TOLERANCE) return false
    if (y < min(y1, y2) - EDGE_TOLERANCE || y > max(y1, y2) + EDGE_TOLERANCE) return false
    val dx = x2 - x1
    val dy = y2 - y1
    val cross = dx * (y - y1) - dy * (x - x1)
    return abs(cross) <= EDGE_TOLERANCE * max(1f, sqrt(dx * dx + dy * dy))
}

/** Whether [x], [y] lies inside the ring or on its edge. */
private fun ringCovers(ring: FloatArray, x: Float, y: Float): Boolean {
    var inside = false
    var j = ring.size - 2
    for (i in 0 until ring.size step 2) {
        val xi = ring[i]
        val yi = ring[i + 1]
        val xj = ring[j]
        val yj = ring[j + 1]
        if (onEdge(xi, yi, xj, yj, x, y)) return true
        if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) inside = !inside
        j = i
    }
    return inside
}

/** Whether every point of [inner] lies inside [outer] or on its edge, which makes [inner] nested. */
private fun ringCoversRing(outer: FloatArray, inner: FloatArray): Boolean {
    var l = Float.MAX_VALUE
    var t = Float.MAX_VALUE
    var r = -Float.MAX_VALUE
    var b = -Float.MAX_VALUE
    for (i in 0 until outer.size step 2) {
        l = min(l, outer[i])
        r = max(r, outer[i])
        t = min(t, outer[i + 1])
        b = max(b, outer[i + 1])
    }
    for (i in 0 until inner.size step 2) {
        val x = inner[i]
        val y = inner[i + 1]
        if (x < l - EDGE_TOLERANCE || x > r + EDGE_TOLERANCE) return false
        if (y < t - EDGE_TOLERANCE || y > b + EDGE_TOLERANCE) return false
        if (!ringCovers(outer, x, y)) return false
    }
    return true
}

private fun ringEqualsReversed(a: FloatArray, b: FloatArray): Boolean {
    if (a.size != b.size) return false
    var i = 0
    var j = b.size - 2
    while (i < a.size) {
        if (a[i] != b[j] || a[i + 1] != b[j + 1]) return false
        i += 2
        j -= 2
    }
    return true
}

private fun reversedRing(ring: FloatArray): FloatArray {
    val out = FloatArray(ring.size)
    var k = 0
    var i = ring.size - 2
    while (i >= 0) {
        out[k] = ring[i]
        out[k + 1] = ring[i + 1]
        k += 2
        i -= 2
    }
    return out
}

/**
 * [rings] wound so that filling them with the non-zero rule draws the union of a country's
 * outlines and still cuts its holes.
 *
 * A country's rings come from several source polygons, and two of them can overlap or repeat
 * each other. Under the even-odd rule that overlap counts as "not the country", so the country
 * loses the overlapping land and disappears altogether when an outline is repeated. Here a
 * repeated outline is dropped, and every remaining ring is wound by how deeply it is nested
 * inside the others: an outline nested an even number of times keeps its direction, while a
 * hole (an enclave, say) nested an odd number of times is reversed, so overlapping outlines add
 * up and holes still cut.
 */
fun woundRings(rings: List<FloatArray>): List<FloatArray> {
    val unique = ArrayList<FloatArray>(rings.size)
    for (ring in rings) {
        val repeated = unique.any { it.size == ring.size && (it.contentEquals(ring) || ringEqualsReversed(it, ring)) }
        if (!repeated) unique.add(ring)
    }
    return unique.mapIndexed { index, ring ->
        var depth = 0
        for ((other, candidate) in unique.withIndex()) {
            if (other != index && ringCoversRing(candidate, ring)) depth++
        }
        val keepPositive = depth % 2 == 0
        if ((ringArea(ring) > 0f) == keepPositive) ring else reversedRing(ring)
    }
}

/** How many times [rings], wound by [woundRings], wrap around the point. */
private fun winding(rings: List<FloatArray>, x: Float, y: Float): Int {
    var winding = 0
    for (ring in rings) {
        var j = ring.size - 2
        for (i in 0 until ring.size step 2) {
            val xi = ring[i]
            val yi = ring[i + 1]
            val xj = ring[j]
            val yj = ring[j + 1]
            val cross = (xj - xi) * (y - yi) - (yj - yi) * (x - xi)
            if (yi <= y) {
                if (yj > y && cross > 0f) winding++
            } else if (yj <= y && cross < 0f) {
                winding--
            }
            j = i
        }
    }
    return winding
}

/**
 * One country (or other territory) as a set of rings.
 *
 * [rings] holds projected map-unit coordinates and [lonLat] the same points in degrees;
 * both are flat arrays [x0, y0, x1, y1, ...]. Rings are closed implicitly.
 */
class MapShape(
    val code: String,
    val covered: Boolean,
    val rings: List<FloatArray>,
    val lonLat: List<FloatArray>,
    val bounds: RectF,
    val labelX: Float,
    val labelY: Float,
) {
    /** [rings] wound so that overlapping outlines add up and holes still cut (see [woundRings]). */
    private val wound: List<FloatArray> by lazy { woundRings(rings) }

    /** Cached outline in map units; draw it under a canvas scale. */
    val path: Path by lazy {
        val p = Path()
        p.fillType = PathFillType.NonZero
        for (ring in wound) {
            p.moveTo(ring[0], ring[1])
            for (i in 2 until ring.size step 2) p.lineTo(ring[i], ring[i + 1])
            p.close()
        }
        p
    }

    val pointCount: Int get() = rings.sumOf { it.size / 2 }

    /** The country's largest landmass. */
    private val largestRing: FloatArray by lazy {
        lonLat.maxByOrNull { abs(ringArea(it)) } ?: lonLat.first()
    }

    /**
     * The part of the country to show when the user looks it up: the largest landmass plus
     * anything within [radiusDeg] of the capital, so France frames metropolitan France instead
     * of French Guiana and Réunion. Falls back to the whole country when the capital is not on
     * the largest landmass (Indonesia, Denmark and Malaysia are like that).
     */
    fun ringsNear(lon: Double, lat: Double, radiusDeg: Double = 12.0): List<FloatArray> {
        val largest = largestRing
        if (!ringContains(largest, lon, lat)) return lonLat
        val cosLat = cos(Math.toRadians(lat.coerceIn(-70.0, 70.0)))
        return lonLat.filter { ring ->
            ring === largest || run {
                val (cx, cy) = ringCentroid(ring)
                val dx = (cx + 360f * ((lon - cx) / 360.0).roundToInt()) - lon
                val dy = cy - lat
                dx * dx * cosLat * cosLat + dy * dy <= radiusDeg * radiusDeg
            }
        }
    }

    /** Projected bounds of [ringsNear] around the capital, for framing the map. */
    fun focusBounds(lon: Double, lat: Double): RectF {
        val xy = FloatArray(2)
        var l = Float.MAX_VALUE
        var t = Float.MAX_VALUE
        var r = -Float.MAX_VALUE
        var b = -Float.MAX_VALUE
        for (ring in ringsNear(lon, lat)) {
            for (i in ring.indices step 2) {
                EqualEarth.project(ring[i].toDouble(), ring[i + 1].toDouble(), xy, 0)
                l = min(l, xy[0]); r = max(r, xy[0])
                t = min(t, xy[1]); b = max(b, xy[1])
            }
        }
        return if (l <= r) RectF(l, t, r, b) else bounds
    }

    /**
     * Whether the point is on the country: inside one of its outlines and not inside a hole, so
     * enclaves stay outside and overlapping outlines do not cancel each other out.
     */
    fun contains(ux: Float, uy: Float): Boolean {
        if (ux < bounds.left || ux > bounds.right || uy < bounds.top || uy > bounds.bottom) return false
        return winding(wound, ux, uy) != 0
    }
}

class WorldGeometry(val shapes: List<MapShape>) {
    /** Countries the app has content for, smallest bounding box first so enclaves win ties. */
    val covered: List<MapShape> = shapes.filter { it.covered }
        .sortedBy { it.bounds.width() + it.bounds.height() }
    val others: List<MapShape> = shapes.filter { !it.covered }
    val byCode: Map<String, MapShape> = shapes.associateBy { it.code }

    /** The country whose outline contains the given map-unit point, if any. */
    fun shapeAt(ux: Float, uy: Float): MapShape? {
        for (shape in covered) if (shape.contains(ux, uy)) return shape
        return null
    }
}

object MapDecoder {
    private val MAGIC = "WAMAP01\n".toByteArray(Charsets.US_ASCII)
    private const val HEADER_BYTES = 24
    private const val TABLE_ENTRY_BYTES = 36
    private const val RING_ENTRY_BYTES = 8

    private class Header(
        val code: String,
        val ringStart: Int,
        val ringCount: Int,
        val labelLon: Float,
        val labelLat: Float,
    )

    /**
     * Decodes the binary written by tools/build_map.py: the covered countries come first in the
     * table, then the other territories. Throws [IllegalArgumentException] if the file is
     * truncated, corrupt or not a map file at all.
     */
    fun decode(bytes: ByteArray): WorldGeometry {
        require(bytes.size > MAGIC.size + HEADER_BYTES) { "map file too small" }
        for (i in MAGIC.indices) require(bytes[i] == MAGIC[i]) { "bad map magic" }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.position(MAGIC.size)
        val nCovered = buf.int
        val nOthers = buf.int
        val nRings = buf.int
        val nPoints = buf.int
        val units = buf.int
        buf.int // reserved
        require(units > 0 && nCovered > 0 && nOthers >= 0 && nRings > 0) { "bad map header" }
        val tableEnd = MAGIC.size + HEADER_BYTES + (nCovered + nOthers) * TABLE_ENTRY_BYTES
        val ringsEnd = tableEnd + nRings * RING_ENTRY_BYTES
        require(bytes.size > ringsEnd) { "map file truncated" }

        val headers = ArrayList<Header>(nCovered + nOthers)
        repeat(nCovered + nOthers) { index ->
            val codeBytes = ByteArray(4)
            buf.get(codeBytes)
            val code = String(codeBytes, Charsets.US_ASCII).trimEnd('\u0000')
            val ringStart = buf.int
            val ringCount = buf.int
            require(ringStart >= 0 && ringCount > 0 && ringStart + ringCount <= nRings) {
                "bad ring range for $code"
            }
            buf.position(buf.position() + 16) // lon/lat bbox: recomputed from the projected points
            val labelLon = buf.float
            val labelLat = buf.float
            headers.add(Header(code, ringStart, ringCount, labelLon, labelLat))
        }

        val pointCount = IntArray(nRings)
        var expected = 0
        repeat(nRings) { r ->
            val start = buf.int
            val count = buf.int
            require(start == expected && count >= 3) { "bad ring table at $r" }
            pointCount[r] = count
            expected += count
        }
        require(expected == nPoints) { "point count mismatch: $expected vs $nPoints" }

        val projRings = Array(nRings) { FloatArray(pointCount[it] * 2) }
        val lonLatRings = Array(nRings) { FloatArray(pointCount[it] * 2) }
        repeat(nRings) { r ->
            var lon = buf.int.toDouble()
            var lat = buf.int.toDouble()
            val out = projRings[r]
            val ll = lonLatRings[r]
            for (i in 0 until pointCount[r]) {
                if (i > 0) {
                    lon += buf.short.toDouble()
                    lat += buf.short.toDouble()
                }
                ll[i * 2] = (lon / units).toFloat()
                ll[i * 2 + 1] = (lat / units).toFloat()
                EqualEarth.project(lon / units, lat / units, out, i * 2)
            }
        }

        val shapes = headers.mapIndexed { index, h ->
            val rings = ArrayList<FloatArray>(h.ringCount)
            val lonLats = ArrayList<FloatArray>(h.ringCount)
            var l = Float.MAX_VALUE
            var t = Float.MAX_VALUE
            var r = -Float.MAX_VALUE
            var b = -Float.MAX_VALUE
            for (ri in h.ringStart until h.ringStart + h.ringCount) {
                val ring = projRings[ri]
                rings.add(ring)
                lonLats.add(lonLatRings[ri])
                for (i in ring.indices step 2) {
                    l = min(l, ring[i]); r = max(r, ring[i])
                    t = min(t, ring[i + 1]); b = max(b, ring[i + 1])
                }
            }
            val label = FloatArray(2)
            EqualEarth.project(h.labelLon.toDouble(), h.labelLat.toDouble(), label, 0)
            MapShape(
                code = h.code,
                covered = index < nCovered,
                rings = rings,
                lonLat = lonLats,
                bounds = RectF(l, t, r, b),
                labelX = label[0],
                labelY = label[1],
            )
        }
        return WorldGeometry(shapes)
    }
}
