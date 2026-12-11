package local.mediahub.tv.core

import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import kotlin.math.abs

/**
 * Shifts PCM audio earlier or later against the picture.
 *
 * A file whose audio was mastered a few frames out of step can be fixed by
 * delaying the samples (positive) or dropping the opening samples (negative).
 * The shift is applied inside the audio sink, so the video is never touched and
 * the timing stays frame-accurate.
 *
 * The delay is fixed for one player instance: changing it rebuilds the player
 * and seeks back to the current position, exactly as a subtitle offset change
 * does. That keeps this processor trivially stateless between seeks and avoids
 * a mid-stream flush that would glitch the sound.
 */
class AudioDelayProcessor(private val delayMs: Long) : BaseAudioProcessor() {

    // Bytes of leading silence to insert (positive delay), or bytes of opening
    // audio to discard (negative delay).
    private var silenceBytes = 0
    private var dropBytes = 0

    override fun isActive(): Boolean = delayMs != 0L

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        inputAudioFormat

    override fun onFlush() {
        val format = inputAudioFormat
        val framesPerMs = format.sampleRate.toLong()
        val frames = (framesPerMs * abs(delayMs) / 1000L).toInt()
        val bytes = frames * format.bytesPerFrame.coerceAtLeast(1)
        if (delayMs > 0) {
            silenceBytes = bytes
            dropBytes = 0
        } else {
            silenceBytes = 0
            dropBytes = bytes
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (dropBytes > 0) {
            val drop = minOf(dropBytes, inputBuffer.remaining())
            inputBuffer.position(inputBuffer.position() + drop)
            dropBytes -= drop
        }

        val audioBytes = inputBuffer.remaining()
        val total = silenceBytes + audioBytes
        if (total == 0) {
            replaceOutputBuffer(0).flip()
            return
        }

        val out = replaceOutputBuffer(total)
        if (silenceBytes > 0) {
            repeat(silenceBytes) { out.put(0) }
            silenceBytes = 0
        }
        out.put(inputBuffer)
        out.flip()
    }
}