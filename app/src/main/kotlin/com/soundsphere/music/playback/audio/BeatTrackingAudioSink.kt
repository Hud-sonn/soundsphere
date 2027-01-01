/**
 * Soundsphere Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.soundsphere.music.playback.audio

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Listens to the audio on its way to the speaker and says where its beat is. Audio passes through unchanged, and nothing
 * is worked out unless [enabled] returns true. Compressed audio played by the phone's sound chip has no beat here.
 */
@UnstableApi
class BeatTrackingAudioSink(
    sink: AudioSink,
    private val enabled: () -> Boolean,
) : ForwardingAudioSink(sink) {
    private class HeardPosition(
        val positionUs: Long,
        val atMs: Long,
    )

    private val tracker = BeatTracker()
    private var sampleRate = 0
    private var channelCount = 0
    private var isReadable = false
    private var lastBufferUs = C.TIME_UNSET

    @Volatile
    private var heard: HeardPosition? = null

    /** The beat that is audible now, or null when the music has no clear one. */
    fun currentBeat(): Beat? {
        val grid = tracker.grid ?: return null
        val position = heard ?: return null
        val sinceMs = (SystemClock.elapsedRealtime() - position.atMs).coerceIn(0, MAX_GUESS_MS)
        return Beat(grid.phaseAt(position.positionUs + sinceMs * 1000), grid.periodUs / 1_000_000f)
    }

    override fun configure(
        inputFormat: Format,
        specifiedBufferSize: Int,
        outputChannels: IntArray?,
    ) {
        isReadable =
            inputFormat.sampleMimeType == MimeTypes.AUDIO_RAW && inputFormat.pcmEncoding == C.ENCODING_PCM_16BIT &&
            inputFormat.sampleRate > 0 && inputFormat.channelCount > 0
        sampleRate = inputFormat.sampleRate
        channelCount = inputFormat.channelCount
        if (!isReadable) tracker.reset()
        super.configure(inputFormat, specifiedBufferSize, outputChannels)
    }

    override fun handleBuffer(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int,
    ): Boolean {
        // A full sink refuses a buffer, and the same one comes again later.
        if (isReadable && presentationTimeUs != lastBufferUs && enabled()) {
            lastBufferUs = presentationTimeUs
            val samples = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            val start = samples.position()
            val frameBytes = channelCount * 2
            val lastChannel = (channelCount.coerceAtMost(2) - 1) * 2
            tracker.add(presentationTimeUs, sampleRate, samples.remaining() / frameBytes) { frame ->
                val at = start + frame * frameBytes
                (samples.getShort(at) + samples.getShort(at + lastChannel)) / 65536f
            }
        }
        return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val positionUs = super.getCurrentPositionUs(sourceEnded)
        heard = if (positionUs == AudioSink.CURRENT_POSITION_NOT_SET) null else HeardPosition(positionUs, SystemClock.elapsedRealtime())
        return positionUs
    }

    override fun flush() {
        forget()
        super.flush()
    }

    override fun reset() {
        forget()
        super.reset()
    }

    private fun forget() {
        tracker.reset()
        heard = null
        lastBufferUs = C.TIME_UNSET
    }

    private companion object {
        const val MAX_GUESS_MS = 250L
    }
}

/** [phase] runs from 0 on a beat to 1 at the next, [periodSeconds] later. */
data class Beat(
    val phase: Float,
    val periodSeconds: Float,
)
