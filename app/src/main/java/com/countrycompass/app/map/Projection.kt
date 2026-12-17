package com.countrycompass.app.map

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Equal Earth projection (Savric, Patterson and Jenny, 2018). Every country keeps its true
 * area relative to the others, which is the point of an atlas: nothing is inflated or squashed.
 *
 * Coordinates are in "map units": x in [-MAX_X, MAX_X], y in [-MAX_Y, MAX_Y].
 */
object EqualEarth {
    private const val A1 = 1.340264
    private const val A2 = -0.081106
    private const val A3 = 0.000893
    private const val A4 = 0.003796
    private val M = sqrt(3.0) / 2.0

    const val MAX_X = 2.70662f
    const val MAX_Y = 1.31736f

    /** Writes the projected x, y into [out] at [index]. */
    fun project(lonDeg: Double, latDeg: Double, out: FloatArray, index: Int) {
        val lambda = lonDeg * PI / 180.0
        val phi = latDeg * PI / 180.0
        val theta = asin(M * sin(phi))
        val t2 = theta * theta
        val t6 = t2 * t2 * t2
        val x = lambda * cos(theta) / (M * (A1 + 3 * A2 * t2 + t6 * (7 * A3 + 9 * A4 * t2)))
        val y = theta * (A1 + A2 * t2 + t6 * (A3 + A4 * t2))
        out[index] = x.toFloat()
        out[index + 1] = y.toFloat()
    }

    fun projectX(lonDeg: Double, latDeg: Double): Float {
        val tmp = FloatArray(2)
        project(lonDeg, latDeg, tmp, 0)
        return tmp[0]
    }

    fun projectY(lonDeg: Double, latDeg: Double): Float {
        val tmp = FloatArray(2)
        project(lonDeg, latDeg, tmp, 0)
        return tmp[1]
    }
}
