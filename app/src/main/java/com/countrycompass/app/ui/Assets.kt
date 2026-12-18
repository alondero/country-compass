package com.countrycompass.app.ui

import android.content.res.AssetManager
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

/** Decodes images out of the APK's assets, downsampled to roughly the size they are drawn at. */
object AssetImages {
    private val cache = LruCache<String, ImageBitmap>(64)

    fun load(assets: AssetManager, path: String, reqWidth: Int): ImageBitmap? {
        if (path.isBlank()) return null
        val key = "$path@$reqWidth"
        cache.get(key)?.let { return it }
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            assets.open(path).use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0) return null
            var sample = 1
            while (bounds.outWidth / sample >= reqWidth * 2 && sample < 16) sample *= 2
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
            }
            val bitmap = assets.open(path).use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
            val image = bitmap.asImageBitmap()
            cache.put(key, image)
            image
        } catch (e: Exception) {
            null
        }
    }
}

@Composable
fun rememberAssetImage(path: String, reqWidth: Int): ImageBitmap? {
    val context = LocalContext.current
    val image = remember(path, reqWidth) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(path, reqWidth) {
        image.value = withContext(Dispatchers.IO) { AssetImages.load(context.assets, path, reqWidth) }
    }
    return image.value
}

/**
 * Shows a flag or history image from the assets. The image is fitted inside the box, so flags
 * with unusual proportions (Nepal) are shown whole rather than cropped.
 */
@Composable
fun AssetImage(
    path: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    reqWidth: Int = 320,
    fit: ContentScale = ContentScale.Fit,
) {
    val image = rememberAssetImage(path, reqWidth)
    Box(modifier.background(Color(0x14000000)), contentAlignment = Alignment.Center) {
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                contentScale = fit,
            )
        }
    }
}

private val grouped: NumberFormat = NumberFormat.getIntegerInstance(Locale.UK)

fun formatCount(value: Long): String = grouped.format(value)

/** "68.6 million", "12,345" - a population figure a teenager can read at a glance. */
fun formatPopulation(population: Long?): String {
    if (population == null || population <= 0) return "Unknown"
    return when {
        population >= 1_000_000_000L -> {
            val b = population / 1_000_000_000.0
            if (b >= 10) String.format(Locale.UK, "%.1f billion", b) else String.format(Locale.UK, "%.2f billion", b)
        }
        population >= 1_000_000L -> {
            val m = population / 1_000_000.0
            if (m >= 10) String.format(Locale.UK, "%.1f million", m) else String.format(Locale.UK, "%.2f million", m)
        }
        else -> formatCount(population)
    }
}

fun formatArea(areaKm2: Double?): String =
    if (areaKm2 == null || areaKm2 <= 0) "Unknown" else String.format(Locale.UK, "%,.0f km²", areaKm2)

fun formatDensity(population: Long?, areaKm2: Double?): String? {
    if (population == null || areaKm2 == null || areaKm2 <= 0) return null
    val d = population / areaKm2
    return when {
        d >= 10 -> String.format(Locale.UK, "about %,.0f people per km²", d)
        else -> String.format(Locale.UK, "about %.1f people per km²", d)
    }
}

private val swatches: List<Pair<List<String>, Color>> = listOf(
    listOf("light blue", "sky blue", "azure") to Color(0xFF6EC6FF),
    listOf("dark blue", "navy", "indigo") to Color(0xFF1A3E8C),
    listOf("blue") to Color(0xFF1E63D0),
    listOf("red", "crimson", "scarlet") to Color(0xFFD32F2F),
    listOf("green") to Color(0xFF2E9E4F),
    listOf("yellow") to Color(0xFFFFD600),
    listOf("gold", "golden") to Color(0xFFFFC107),
    listOf("orange") to Color(0xFFFF8F00),
    listOf("black") to Color(0xFF212121),
    listOf("white", "silver") to Color(0xFFFFFFFF),
    listOf("purple", "violet") to Color(0xFF7B1FA2),
    listOf("brown", "maroon") to Color(0xFF6D4C41),
    listOf("grey", "gray") to Color(0xFF9E9E9E),
    listOf("turquoise", "teal", "cyan") to Color(0xFF00ACC1),
)

/** A colour swatch for a flag element such as "Blue" or "White star", if one is named. */
fun swatchFor(part: String): Color? {
    val lower = part.lowercase(Locale.ROOT)
    for ((names, color) in swatches) if (names.any { lower.contains(it) }) return color
    return null
}

fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

fun Float.roundPx(): Int = this.roundToInt()
