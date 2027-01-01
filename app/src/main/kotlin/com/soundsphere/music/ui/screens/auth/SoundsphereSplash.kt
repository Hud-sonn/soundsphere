/**
 * Soundsphere Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.soundsphere.music.ui.screens.auth

import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soundsphere.music.R
import com.soundsphere.music.ui.component.Mascot
import com.soundsphere.music.ui.component.MascotMood
import com.soundsphere.music.ui.theme.bbhBartle
import com.soundsphere.music.ui.theme.hankenGrotesk
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Duration of the fade + zoom that takes the splash overlay away after login. */
const val SplashExitAnimationMillis = 650

private val Mint = Color(0xFF45E6D0)
private val Teal = Color(0xFF2FD3C9)
private val Blue = Color(0xFF1F6FE0)
private val Shimmer = listOf(Color(0xFF5FF0DC), Color(0xFF5AA2FF), Color.White, Color(0xFF5AA2FF), Color(0xFF5FF0DC))

/** Seconds since the screen opened, for movement that never ends. Stands still when animations are off. */
@Composable
private fun rememberBrandClock(): FloatState {
    val context = LocalContext.current
    val moves = remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f }
    val clock = remember { mutableFloatStateOf(1f) }
    produceState(Unit, moves) {
        if (!moves) return@produceState
        val start = withFrameNanos { it }
        while (true) withFrameNanos { clock.floatValue = 1f + (it - start) / 1e9f }
    }
    return clock
}

/** The deep blue background of the sign-in and splash screens, with rolling waves and music bars along the bottom. */
@Composable
fun BrandBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val clock = rememberBrandClock()
    val wave = remember { Path() }
    Box(modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val seconds = clock.floatValue
            drawRect(
                Brush.linearGradient(
                    0f to OceanAuthColors.background,
                    0.55f to Color(0xFF062A4A),
                    1f to Color(0xFF05485A),
                    end = Offset(size.width, size.height),
                ),
            )
            drawWave(wave, 170.dp.toPx(), 18.dp.toPx(), 420.dp.toPx(), -seconds / 26, Blue.copy(alpha = 0.16f))
            drawWave(wave, 130.dp.toPx(), 14.dp.toPx(), 280.dp.toPx(), seconds / 16, Teal.copy(alpha = 0.13f))
            drawBars(seconds)
        }
        content()
    }
}

/** Draws a wave [top] above the bottom edge. [travel] counts how many widths of the screen it has rolled. */
private fun DrawScope.drawWave(
    path: Path,
    top: Float,
    height: Float,
    length: Float,
    travel: Float,
    color: Color,
) {
    path.rewind()
    path.moveTo(0f, size.height)
    val step = length / 24
    var x = 0f
    while (x < size.width + step) {
        val angle = 2 * PI.toFloat() * (x + travel * 1200.dp.toPx()) / length
        path.lineTo(x, size.height - top + height * sin(angle))
        x += step
    }
    path.lineTo(x, size.height)
    path.close()
    drawPath(path, color)
}

private fun DrawScope.drawBars(seconds: Float) {
    val spacing = 15.dp.toPx()
    val width = 9.dp.toPx()
    val count = (size.width / spacing).toInt() + 1
    val brush = Brush.verticalGradient(listOf(Mint, Blue), size.height - 90.dp.toPx(), size.height)
    for (i in 0 until count) {
        // Uneven speeds and heights, so the bars never move as one.
        val tall = (38 + 26 * sin(i * 0.9f) + 20 * abs(sin(i * 2.3f))).dp.toPx()
        val level = 0.62f + 0.38f * sin(seconds * (3.6f + 2.2f * abs(sin(i * 5.1f))) + i * 1.7f)
        val height = tall * level
        drawRoundRect(
            brush = brush,
            topLeft = Offset(i * spacing + (spacing - width) / 2, size.height - height),
            size = Size(width, height + width),
            cornerRadius = CornerRadius(width / 2),
            alpha = 0.55f,
        )
    }
}

/** The app's logo, gently floating, with rings of sound spreading from it. */
@Composable
fun FloatingLogo(
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val clock = rememberBrandClock()
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            for (i in 0..2) {
                val age = (clock.floatValue / 4.2f + i / 3f) % 1f
                drawCircle(
                    color = Teal,
                    radius = this.size.minDimension * (0.36f + 0.26f * age),
                    alpha = 0.55f * (1 - age),
                    style = Stroke(1.5.dp.toPx()),
                )
            }
        }
        Image(
            painter = painterResource(R.drawable.soundsphere_foreground_mark),
            contentDescription = null,
            modifier =
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val sway = sin(clock.floatValue * 1.26f)
                        translationY = -4.dp.toPx() * sway
                        rotationZ = 2 * sway
                    },
        )
    }
}

/** The app's name with light running through it. */
@Composable
fun ShimmeringName(
    fontSize: Int,
    modifier: Modifier = Modifier,
) {
    val clock = rememberBrandClock()
    BasicText(
        text = stringResource(R.string.app_name_short).uppercase(),
        style = TextStyle(color = Color.White, fontFamily = bbhBartle, fontSize = fontSize.sp, textAlign = TextAlign.Center),
        maxLines = 1,
        modifier =
            modifier
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val start = size.width * 1.4f * (clock.floatValue / 4f)
                    drawRect(
                        Brush.linearGradient(
                            Shimmer,
                            start = Offset(start, 0f),
                            end = Offset(start + size.width * 1.4f, 0f),
                            tileMode = TileMode.Repeated,
                        ),
                        blendMode = BlendMode.SrcIn,
                    )
                },
    )
}

/**
 * The animated welcome: logo, name and the dancing mascot. Shown before signing in, and right after it while Home loads.
 */
@Composable
fun SoundsphereSplash(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        FloatingLogo(size = 200.dp)
        Spacer(Modifier.height(20.dp))
        ShimmeringName(fontSize = 25)
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.splash_tagline),
            color = OceanAuthColors.secondaryText,
            fontFamily = hankenGrotesk,
            fontSize = 16.sp,
        )
        Spacer(Modifier.height(36.dp))
        Mascot(mood = MascotMood.DANCING, beat = { null }, modifier = Modifier.size(width = 96.dp, height = 112.dp))
    }
}
