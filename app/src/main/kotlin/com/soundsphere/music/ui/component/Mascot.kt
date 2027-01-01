/**
 * Soundsphere Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.soundsphere.music.ui.component

import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.soundsphere.music.LocalPlayerConnection
import com.soundsphere.music.playback.audio.Beat
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

enum class MascotMood { DANCING, IDLE, SLEEPING, LOADING }

/** Used until a beat is known. A song without one keeps the last tempo. */
private const val RESTING_BEAT_SECONDS = 0.7f
private const val DOZE_OFF_SECONDS = 6f
private const val SLEEP_MOTION_SECONDS = 40f

private val Navy = Color(0xFF1F4F8F)
private val Teal = Color(0xFF0FA3AD)
private val TealShade = Color(0xFF0A7F8C)
private val Coral = Color(0xFFFF6B57)
private val CoralShade = Color(0xFFD94A3D)
private val Skin = Color(0xFFFFE3C4)
private val SkinShade = Color(0xFFF5C99B)
private val Ink = Color(0xFF1B2430)
private val NavyShade = Color(0xFF163863)

/** Light falls from the top left. Each brush rounds a flat shape by fading from lit to shaded. */
private val HeadLight = ball(48f, 36f, 52f, Color(0xFFFFF4E4), Skin, SkinShade)
private val HairLight = ball(46f, 24f, 46f, Color(0xFF4C86CE), Navy, NavyShade)
private val BodyLight = ball(52f, 84f, 34f, Color(0xFF45CCD2), Teal, TealShade)
private val CupLight = Brush.verticalGradient(listOf(Color(0xFFFF9684), Coral, CoralShade), 38f, 61f)
private val BandLight = Brush.horizontalGradient(listOf(Color(0xFFFF9684), Coral, CoralShade), 27f, 93f)
private val RecordLight = Brush.linearGradient(listOf(Color(0xFF55657A), Ink, Ink), Offset(49f, 89f), Offset(71f, 111f))

private fun ball(
    x: Float,
    y: Float,
    radius: Float,
    lit: Color,
    plain: Color,
    shaded: Color,
) = Brush.radialGradient(listOf(lit, plain, shaded), Offset(x, y), radius)

/** The mascot, standing on the mini player. It never takes touches, so what lies behind it still works. */
@Composable
fun MascotOnMiniPlayer(sheetState: BottomSheetState) {
    val isVisible by remember(sheetState) { derivedStateOf { !sheetState.isDismissed && sheetState.progress < 0.25f } }
    if (!isVisible) return
    val playerConnection = LocalPlayerConnection.current ?: return
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsStateWithLifecycle(false)
    val playbackState by playerConnection.playbackState.collectAsStateWithLifecycle()

    // Stops with the screen, so music in the background costs no extra battery.
    LifecycleStartEffect(playerConnection) {
        playerConnection.service.isBeatTracked = true
        onStopOrDispose { playerConnection.service.isBeatTracked = false }
    }

    Box(Modifier.fillMaxSize()) {
        Mascot(
            mood =
                when {
                    !isPlaying -> MascotMood.SLEEPING
                    playbackState == Player.STATE_BUFFERING -> MascotMood.LOADING
                    else -> MascotMood.DANCING
                },
            beat = playerConnection.service::currentBeat,
            modifier =
                Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = (-100).dp)
                    .size(width = 48.dp, height = 56.dp)
                    .graphicsLayer {
                        translationY = 3.dp.toPx() - sheetState.value.toPx()
                        alpha = 1f - (sheetState.progress * 4).coerceIn(0f, 1f)
                    },
        )
    }
}

/**
 * A small listener with headphones. [beat] is asked on every drawn frame while it dances. A song that has just been
 * paused leaves it standing for a moment before it sits down to sleep. It keeps still when animations are off.
 */
@Composable
fun Mascot(
    mood: MascotMood,
    beat: () -> Beat?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val moves =
        remember {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        }
    val motion = remember { MascotMotion() }
    val frame = remember { mutableLongStateOf(0L) }

    LaunchedEffect(mood, moves) {
        motion.show(mood)
        frame.longValue++
        if (!moves) {
            if (mood == MascotMood.SLEEPING) motion.advance(DOZE_OFF_SECONDS + 1f, null)
            frame.longValue++
            return@LaunchedEffect
        }
        var last = withFrameNanos { it }
        while (!motion.isAtRest) {
            val now = withFrameNanos { it }
            val seconds = (now - last) / 1e9f
            // Slow moods need few pictures, which spares the battery.
            if (seconds < if (motion.shown == MascotMood.DANCING) 0.025f else 0.05f) continue
            last = now
            motion.advance(min(seconds, 0.1f), if (mood == MascotMood.DANCING) beat() else null)
            frame.longValue++
        }
    }

    val drawing = remember { MascotDrawing() }
    Canvas(modifier) {
        frame.longValue
        scale(size.width / 120f, size.height / 140f, Offset.Zero) {
            with(drawing) { drawMascot(motion.pose(), motion) }
        }
    }
}

/** Keeps the mascot's own time, so that a new tempo or a corrected beat never makes it jump. */
private class MascotMotion {
    private var mood = MascotMood.IDLE

    /** Counts beats; the fraction is the way to the next one. */
    var beats = 0f
        private set
    var seconds = 0f
        private set
    private var inMood = 0f
    private var beatSeconds = RESTING_BEAT_SECONDS

    val shown get() = if (mood == MascotMood.SLEEPING && inMood < DOZE_OFF_SECONDS) MascotMood.IDLE else mood

    val isAtRest get() = mood == MascotMood.SLEEPING && inMood > DOZE_OFF_SECONDS + SLEEP_MOTION_SECONDS

    fun show(newMood: MascotMood) {
        if (newMood != mood) inMood = 0f
        mood = newMood
    }

    fun advance(
        elapsed: Float,
        beat: Beat?,
    ) {
        seconds += elapsed
        inMood += elapsed
        if (beat != null) beatSeconds = beat.periodSeconds
        beats += elapsed / beatSeconds
        if (beat != null) {
            var error = beat.phase - (beats - floor(beats))
            if (error > 0.5f) error -= 1f
            if (error < -0.5f) error += 1f
            beats += error * min(1f, elapsed * 5f)
        }
    }

    fun pose(): MascotPose {
        val t = seconds
        return when (shown) {
            MascotMood.IDLE ->
                MascotPose(
                    drop = sin(t * 2),
                    tilt = sin(t * 0.9f) * 3,
                    look = sin(t * 0.6f) * 1.5f,
                    eyes = if (t % 3.6f < 0.13f) Eyes.CLOSED else Eyes.OPEN,
                )

            MascotMood.DANCING -> dance(beats)

            MascotMood.SLEEPING ->
                MascotPose(
                    drop = 17 + sin(t * 1.4f) * 0.8f,
                    tilt = 11 + sin(t * 1.4f) * 1.5f,
                    leftHand = Offset(44f, 118f),
                    rightHand = Offset(76f, 118f),
                    isSitting = true,
                    eyes = Eyes.CLOSED,
                    mouth = Mouth.ASLEEP,
                )

            MascotMood.LOADING ->
                MascotPose(
                    drop = sin(t * 4) * 0.7f,
                    look = sin(t * 2) * 2,
                    leftHand = Offset(45f, 101f),
                    rightHand = Offset(75f, 101f),
                    rightFoot = Offset(0f, max(0f, sin(t * 7)) * 4),
                    eyes = if (t % 3f < 0.12f) Eyes.CLOSED else Eyes.OPEN,
                    mouth = Mouth.WAITING,
                )
        }
    }
}

private enum class Move { SWAY, CLAP, POINT, JUMP, NOD, SHUFFLE, SPIN, TWIST }

private const val BEATS_PER_MOVE = 8

/** Every third move comes next, which goes through all of them before one returns. */
private fun moveAt(turn: Int) = Move.entries[Math.floorMod(turn * 3, Move.entries.size)]

/** The dance at a point in time counted in beats. A new move takes over during its first half beat. */
private fun dance(beats: Float): MascotPose {
    val turn = floor(beats / BEATS_PER_MOVE).toInt()
    val pose = moveAt(turn).pose(beats)
    val taken = min(1f, (beats - turn * BEATS_PER_MOVE) * 2)
    return if (taken < 1f && turn > 0) lerp(moveAt(turn - 1).pose(beats), pose, taken * taken * (3 - 2 * taken)) else pose
}

private fun Move.pose(beats: Float): MascotPose {
    val phase = beats - floor(beats)
    val count = Math.floorMod(floor(beats).toInt(), BEATS_PER_MOVE)
    val side = if (count % 2 == 0) -1f else 1f
    // Goes from one side to the other early in the beat and then holds.
    val swing = -side + 2 * side * (1 - (1 - min(1f, phase * 2.4f)).pow(3))
    val up = (swing + 1) / 2
    val step = sin(phase * PI.toFloat())
    val hit = exp(-5 * phase)
    return when (this) {
        Move.SWAY ->
            MascotPose(
                drop = 5 * hit - 3 * step,
                lean = swing * 6,
                tilt = swing * 7,
                leftHand = Offset(27 - 4 * up, 104 - 44 * up),
                rightHand = Offset(97 - 4 * up, 60 + 44 * up),
                leftFoot = Offset(0f, max(0f, swing) * step * 7),
                rightFoot = Offset(0f, max(0f, -swing) * step * 7),
                eyes = Eyes.HAPPY,
                mouth = Mouth.SINGING,
            )

        Move.CLAP ->
            MascotPose(
                drop = 3 * hit,
                shift = swing * 9,
                lean = swing * 4,
                tilt = -swing * 5,
                leftHand = Offset(55 - 19 * step, 92 - 6 * step),
                rightHand = Offset(65 + 19 * step, 92 - 6 * step),
                leftFoot = Offset(0f, max(0f, -side) * step * 6),
                rightFoot = Offset(0f, max(0f, side) * step * 6),
                eyes = Eyes.HAPPY,
            )

        Move.POINT -> {
            val reach = Offset(74 + 28 * up, 112 - 62 * up)
            val hip = Offset(39f, 103f)
            val isRight = count < BEATS_PER_MOVE / 2
            MascotPose(
                drop = 4 * hit,
                lean = (if (isRight) 1 else -1) * (up * 9 - 4),
                tilt = (if (isRight) 1 else -1) * (up * 10 - 4),
                leftHand = if (isRight) hip else mirrored(reach),
                rightHand = if (isRight) reach else mirrored(hip),
                look = if (isRight) 2 * up else -2 * up,
                mouth = Mouth.SINGING,
            )
        }

        Move.JUMP ->
            MascotPose(
                drop = 7 * hit,
                hop = 11 * step,
                tilt = swing * 4,
                leftHand = Offset(29 - 3 * step, 60 - 10 * step),
                rightHand = Offset(91 + 3 * step, 60 - 10 * step),
                leftFoot = Offset(-3 * step, 0f),
                rightFoot = Offset(3 * step, 0f),
                eyes = Eyes.HAPPY,
                mouth = Mouth.SINGING,
            )

        Move.NOD ->
            MascotPose(
                drop = 2 * hit,
                nod = 6 * hit,
                lean = swing * 2,
                tilt = swing * 5,
                leftHand = Offset(23f, 62 + 6 * hit),
                rightHand = Offset(97f, 62 + 6 * hit),
                rightFoot = Offset(3f, step * 4),
                eyes = Eyes.CLOSED,
            )

        Move.SHUFFLE ->
            MascotPose(
                drop = 4 * hit - 2 * step,
                lean = -swing * 4,
                tilt = swing * 3,
                leftHand = Offset(35f, 104 - 24 * up),
                rightHand = Offset(85f, 80 + 24 * up),
                leftFoot = Offset(-13 * up, 5 * up),
                rightFoot = Offset(13 * (1 - up), 5 * (1 - up)),
                eyes = Eyes.HAPPY,
            )

        Move.SPIN -> {
            val spin = min(1f, (count % 4 + phase) / 1.5f)
            val angle = spin * spin * (3 - 2 * spin) * 2 * PI.toFloat()
            MascotPose(
                drop = 4 * hit - 3 * step,
                turn = cos(angle),
                tilt = if (spin < 1f) 0f else swing * 6,
                leftHand = Offset(24f, 84 - 8 * step),
                rightHand = Offset(96f, 84 - 8 * step),
                rightFoot = Offset(0f, step * 5),
                eyes = Eyes.HAPPY,
                mouth = Mouth.SINGING,
            )
        }

        Move.TWIST ->
            MascotPose(
                drop = 5 + 3 * hit,
                lean = -swing * 9,
                tilt = swing * 12,
                leftHand = Offset(30 - 5 * swing, 94 + 8 * swing),
                rightHand = Offset(90 - 5 * swing, 94 - 8 * swing),
                leftFoot = Offset(swing * 5, 0f),
                rightFoot = Offset(swing * 5, 0f),
                eyes = Eyes.HAPPY,
                mouth = Mouth.SINGING,
            )
    }
}

private fun mirrored(hand: Offset) = Offset(120 - hand.x, hand.y)

private fun lerp(
    from: MascotPose,
    to: MascotPose,
    part: Float,
) = MascotPose(
    drop = lerp(from.drop, to.drop, part),
    hop = lerp(from.hop, to.hop, part),
    shift = lerp(from.shift, to.shift, part),
    turn = lerp(from.turn, to.turn, part),
    lean = lerp(from.lean, to.lean, part),
    tilt = lerp(from.tilt, to.tilt, part),
    nod = lerp(from.nod, to.nod, part),
    leftHand = lerp(from.leftHand, to.leftHand, part),
    rightHand = lerp(from.rightHand, to.rightHand, part),
    leftFoot = lerp(from.leftFoot, to.leftFoot, part),
    rightFoot = lerp(from.rightFoot, to.rightFoot, part),
    look = lerp(from.look, to.look, part),
    eyes = to.eyes,
    mouth = to.mouth,
)

private enum class Eyes { OPEN, CLOSED, HAPPY }

private enum class Mouth { SMILE, SINGING, WAITING, ASLEEP }

/** Lengths are in the 120 by 140 space of the drawing, angles in degrees. */
private class MascotPose(
    /** How far the hips sink towards the feet, and how far everything leaves the ground. */
    val drop: Float = 0f,
    val hop: Float = 0f,
    val shift: Float = 0f,
    /** Width while turning: 1 faces the viewer, -1 shows the back. */
    val turn: Float = 1f,
    val lean: Float = 0f,
    val tilt: Float = 0f,
    val nod: Float = 0f,
    val leftHand: Offset = Offset(36f, 106f),
    val rightHand: Offset = Offset(84f, 106f),
    /** Steps outwards or sideways, and up. */
    val leftFoot: Offset = Offset.Zero,
    val rightFoot: Offset = Offset.Zero,
    val look: Float = 0f,
    val isSitting: Boolean = false,
    val eyes: Eyes = Eyes.OPEN,
    val mouth: Mouth = Mouth.SMILE,
)

/** Holds the shapes that stay the same between frames. */
private class MascotDrawing {
    private val path = Path()
    private val head = Path().apply { addOval(Rect(29f, 18f, 91f, 76f)) }
    private val body = Path().apply { addRoundRect(RoundRect(42f, 77f, 78f, 111f, CornerRadius(14f))) }
    private val hair =
        Path().apply {
            moveTo(24f, 46f)
            quadraticTo(36f, 41f, 42f, 30f)
            quadraticTo(58f, 40f, 95f, 35f)
            lineTo(95f, 10f)
            lineTo(24f, 10f)
            close()
        }
    private val letter =
        Path().apply {
            moveTo(64f, 90.5f)
            quadraticTo(60f, 87f, 57f, 90f)
            quadraticTo(55f, 94f, 60f, 95f)
            quadraticTo(65.5f, 96f, 63f, 100f)
            quadraticTo(60f, 103f, 56f, 99.5f)
        }

    fun DrawScope.drawMascot(
        pose: MascotPose,
        motion: MascotMotion,
    ) {
        val isBack = pose.turn < 0f
        // The shadow on the ground shrinks as the feet leave it.
        oval(60 + pose.shift, 132.5f, (if (pose.isSitting) 36f else 25f) - pose.hop, 2.6f, Color.Black.copy(alpha = 0.2f))
        translate(pose.shift, -pose.hop) {
            // Never quite edge-on, where nothing would be left to see.
            scale(max(0.12f, abs(pose.turn)), 1f, Offset(60f, 0f)) {
                val hip = 104 + pose.drop
                val leftFoot = Offset((if (pose.isSitting) 38f else 51f) + pose.leftFoot.x, 131 - pose.leftFoot.y)
                val rightFoot = Offset((if (pose.isSitting) 82f else 69f) + pose.rightFoot.x, 131 - pose.rightFoot.y)
                curve(54f, hip, if (pose.isSitting) 42f else 50f, 118f, leftFoot.x, leftFoot.y - 4, 8f, Navy)
                curve(66f, hip, if (pose.isSitting) 78f else 70f, 118f, rightFoot.x, rightFoot.y - 4, 8f, Navy)
                shoe(leftFoot.x - 10, leftFoot.y)
                shoe(rightFoot.x - 6, rightFoot.y)

                rotate(pose.lean, Offset(60f, hip)) {
                    translate(top = pose.drop) {
                        drawPath(body, BodyLight)
                        if (!isBack) drawPath(letter, Color.White, style = Stroke(2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                        if (motion.shown == MascotMood.LOADING) record(motion.seconds * 230)
                    }
                    arm(45f, pose.drop, pose.leftHand, -7f, Teal)
                    arm(75f, pose.drop, pose.rightHand, 7f, TealShade)
                    translate(top = pose.drop + pose.nod) {
                        rotate(pose.tilt, Offset(60f, 74f)) { face(pose, isBack) }
                    }
                }
            }
        }
        if (motion.shown == MascotMood.SLEEPING) snores(motion.seconds)
    }

    private fun DrawScope.face(
        pose: MascotPose,
        isBack: Boolean,
    ) {
        drawPath(head, if (isBack) HairLight else HeadLight)
        if (!isBack) {
            clipPath(head) {
                // The shadow the hair casts on the forehead.
                translate(top = 2.5f) { drawPath(hair, SkinShade) }
                drawPath(hair, HairLight)
            }
        }
        curve(57f, 20f, 58f, 10f, 67f, 9f, 5f, Navy)
        drawArc(BandLight, 185f, 170f, false, Offset(26.5f, 13f), Size(67f, 68f), style = Stroke(5.5f))
        drawRoundRect(CupLight, Offset(21f, 38f), Size(12f, 23f), CornerRadius(6f))
        drawRoundRect(CupLight, Offset(87f, 38f), Size(12f, 23f), CornerRadius(6f))
        if (isBack) return
        oval(40f, 60f, 4.6f, 2.8f, Coral.copy(alpha = 0.4f))
        oval(80f, 60f, 4.6f, 2.8f, Coral.copy(alpha = 0.4f))

        eye(48f + pose.look, pose.eyes)
        eye(72f + pose.look, pose.eyes)
        when (pose.mouth) {
            Mouth.SMILE -> curve(55f, 60f, 60f, 65f, 65f, 60f, 2.6f, Ink)
            Mouth.WAITING -> curve(57f, 62f, 60f, 62f, 63f, 62f, 2.6f, Ink)
            Mouth.ASLEEP -> oval(60f, 62.5f, 2.4f, 2.8f, Ink)
            Mouth.SINGING -> {
                path.rewind()
                path.moveTo(53.5f, 59f)
                path.quadraticTo(60f, 60.5f, 66.5f, 59f)
                path.quadraticTo(66f, 69f, 60f, 69f)
                path.quadraticTo(54f, 69f, 53.5f, 59f)
                drawPath(path, Ink)
                oval(60f, 66.6f, 3.4f, 1.8f, Coral)
            }
        }
    }

    private fun DrawScope.eye(
        x: Float,
        eyes: Eyes,
    ) {
        when (eyes) {
            Eyes.OPEN -> {
                oval(x, 51f, 3.7f, 4.8f, Ink)
                oval(x + 1.2f, 49.2f, 1.3f, 1.5f, Color.White)
            }

            Eyes.CLOSED -> curve(x - 4, 51f, x, 55f, x + 4, 51f, 2.8f, Ink)
            Eyes.HAPPY -> curve(x - 4, 53f, x, 46f, x + 4, 53f, 2.8f, Ink)
        }
    }

    private fun DrawScope.arm(
        shoulderX: Float,
        drop: Float,
        hand: Offset,
        bend: Float,
        color: Color,
    ) {
        val shoulderY = 86 + drop
        curve(shoulderX, shoulderY, (shoulderX + hand.x) / 2 + bend, (shoulderY + hand.y) / 2 + 4, hand.x, hand.y, 8f, color)
        curve(
            shoulderX - 1.4f,
            shoulderY - 1.4f,
            (shoulderX + hand.x) / 2 + bend - 1.4f,
            (shoulderY + hand.y) / 2 + 2.6f,
            hand.x - 1.4f,
            hand.y - 1.4f,
            2.4f,
            Color.White.copy(alpha = 0.28f),
        )
        oval(hand.x, hand.y, 5.6f, 5.6f, SkinShade)
        oval(hand.x - 0.8f, hand.y - 0.9f, 4.4f, 4.4f, Skin)
    }

    private fun DrawScope.shoe(
        x: Float,
        y: Float,
    ) {
        drawRoundRect(Coral, Offset(x, y - 7), Size(16f, 9f), CornerRadius(4.5f))
        drawRoundRect(CoralShade, Offset(x, y - 1), Size(16f, 3f), CornerRadius(1.5f))
    }

    private fun DrawScope.record(turn: Float) {
        drawOval(RecordLight, Offset(45f, 85f), Size(30f, 30f))
        oval(60f, 100f, 5f, 5f, Coral)
        for (start in 0..180 step 180) {
            drawArc(Color.White.copy(alpha = 0.55f), turn + start, 46f, false, Offset(50f, 90f), Size(20f, 20f), style = Stroke(1.6f))
        }
    }

    private fun DrawScope.snores(seconds: Float) {
        for (i in 0..2) {
            val age = (seconds * 0.35f + i / 3f) % 1f
            val half = (3 + age * 4) / 2
            val x = 94 + age * 12 + sin(age * 6) * 2
            val y = 44 - age * 32
            path.rewind()
            path.moveTo(x - half, y - half)
            path.lineTo(x + half, y - half)
            path.lineTo(x - half, y + half)
            path.lineTo(x + half, y + half)
            drawPath(path, Teal.copy(alpha = sin(age * PI.toFloat())), style = Stroke(2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }

    private fun DrawScope.oval(
        x: Float,
        y: Float,
        radiusX: Float,
        radiusY: Float,
        color: Color,
    ) = drawOval(color, Offset(x - radiusX, y - radiusY), Size(radiusX * 2, radiusY * 2))

    private fun DrawScope.curve(
        fromX: Float,
        fromY: Float,
        viaX: Float,
        viaY: Float,
        toX: Float,
        toY: Float,
        width: Float,
        color: Color,
    ) {
        path.rewind()
        path.moveTo(fromX, fromY)
        path.quadraticTo(viaX, viaY, toX, toY)
        drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round))
    }
}
