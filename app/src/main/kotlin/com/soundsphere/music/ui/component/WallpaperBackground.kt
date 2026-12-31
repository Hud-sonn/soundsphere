/**
 * Soundsphere Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.soundsphere.music.ui.component

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.scale
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.request.transformations
import coil3.size.Size
import coil3.transform.Transformation
import kotlin.math.roundToInt

const val DEFAULT_WALLPAPER_BLUR = 0.25f
const val DEFAULT_WALLPAPER_DIM = 0.7f

/** Below this, text on a bright or busy picture stops being readable. */
const val MIN_WALLPAPER_DIM = 0.3f
const val MAX_WALLPAPER_DIM = 0.9f
private const val DARK_DIM_FACTOR = 0.75f

/** Whether a wallpaper is drawn behind the app, so screens shouldn't paint over it. */
val LocalWallpaperActive = staticCompositionLocalOf { false }

/** Background for a full screen: see-through while a wallpaper is shown. */
@Composable
@ReadOnlyComposable
fun screenBackgroundColor(pureBlack: Boolean = false): Color =
    when {
        LocalWallpaperActive.current -> Color.Transparent
        pureBlack -> Color.Black
        else -> MaterialTheme.colorScheme.background
    }

/**
 * The user's picture, softened by [blur] (0 to 1) and covered with the theme's
 * surface color at [dim] opacity so content on top stays readable. The cover is
 * denser at the top and bottom, where the system bars and controls are.
 */
@Composable
fun WallpaperBackground(
    uri: String,
    blur: Float,
    dim: Float,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val request =
        remember(context, uri, blur) {
            ImageRequest.Builder(context)
                .data(uri)
                // A fade that starts behind the splash screen sometimes never gets drawn.
                .crossfade(false)
                .apply {
                    if (blur > 0f) {
                        size(Size(BLUR_SIZE, BLUR_SIZE))
                        transformations(BlurTransformation(blur))
                    }
                }.build()
        }
    val surface = MaterialTheme.colorScheme.surface
    val scrim =
        remember(surface, dim) {
            // Light text on a darkened picture reads well with a thinner cover.
            val cover = if (surface.luminance() < 0.5f) (dim * DARK_DIM_FACTOR).coerceAtLeast(MIN_WALLPAPER_DIM) else dim
            val edge = surface.copy(alpha = (cover + 0.15f).coerceAtMost(0.95f))
            val middle = surface.copy(alpha = cover)
            Brush.verticalGradient(0f to edge, 0.25f to middle, 0.7f to middle, 1f to edge)
        }
    Box(modifier) {
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(Modifier.fillMaxSize().background(scrim))
    }
}

/** Shortest side of the blurred copy. Blur hides the lost detail, and small is fast. */
private const val BLUR_SIZE = 270
private const val MIN_BLUR_RADIUS = 2
private const val MAX_BLUR_RADIUS = 16
private const val BLUR_PASSES = 3

/**
 * Blurs once when the picture loads, and Coil keeps the result. Unlike
 * Modifier.blur this works below Android 12 and costs nothing while scrolling.
 */
private class BlurTransformation(private val amount: Float) : Transformation() {
    override val cacheKey = "wallpaper-blur-$amount"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val ratio = BLUR_SIZE.toFloat() / minOf(input.width, input.height)
        val width = (input.width * ratio).roundToInt().coerceAtLeast(1)
        val height = (input.height * ratio).roundToInt().coerceAtLeast(1)
        val pixels = IntArray(width * height)
        input.scale(width, height).getPixels(pixels, 0, width, 0, 0, width, height)
        val radius = (amount * MAX_BLUR_RADIUS).roundToInt().coerceAtLeast(MIN_BLUR_RADIUS)
        blurPixels(pixels, width, height, radius)
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }
}

/** Repeated box blur, which comes close to a Gaussian. Alpha becomes opaque. */
internal fun blurPixels(pixels: IntArray, width: Int, height: Int, radius: Int) {
    val line = IntArray(maxOf(width, height))
    repeat(BLUR_PASSES) {
        for (y in 0 until height) blurLine(pixels, y * width, 1, width, radius, line)
        for (x in 0 until width) blurLine(pixels, x, width, height, radius, line)
    }
}

private fun blurLine(pixels: IntArray, start: Int, step: Int, length: Int, radius: Int, line: IntArray) {
    for (i in 0 until length) line[i] = pixels[start + i * step]
    var red = 0
    var green = 0
    var blue = 0

    fun add(index: Int, sign: Int) {
        val color = line[index.coerceIn(0, length - 1)]
        red += sign * (color shr 16 and 0xFF)
        green += sign * (color shr 8 and 0xFF)
        blue += sign * (color and 0xFF)
    }
    for (i in -radius..radius) add(i, 1)
    val window = 2 * radius + 1
    for (i in 0 until length) {
        pixels[start + i * step] =
            (0xFF shl 24) or (red / window shl 16) or (green / window shl 8) or (blue / window)
        add(i + radius + 1, 1)
        add(i - radius, -1)
    }
}
