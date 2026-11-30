package net.prototux.aare.tts

import net.prototux.aare.aap.pcm.PcmFormat
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * A short tone on the car's voice channel when a car app (an assistant) starts and stops using
 * the car's mic, like Android Auto's: the driver hears when to speak and when it stopped
 * listening without looking. Rising for start, falling for stop. Nothing when no car is connected.
 */
object ListenTones {
    /** Whether the last tone was the start one: a mic handed straight to a new listener doesn't beep again. */
    @Volatile private var listening = false

    @Synchronized
    fun play(start: Boolean) {
        if (start == listening) return
        listening = start
        val car = CarVoice.current ?: return
        car.push(tone(car.format, start))
    }

    /** Two short notes, 16-bit little-endian PCM in [format]. */
    internal fun tone(format: PcmFormat, start: Boolean): ByteArray {
        val notes = if (start) listOf(LOW_HZ, HIGH_HZ) else listOf(HIGH_HZ, LOW_HZ)
        val noteFrames = format.rate * NOTE_MS / 1000
        val gapFrames = format.rate * GAP_MS / 1000
        val fadeFrames = format.rate * FADE_MS / 1000
        val frames = noteFrames * notes.size + gapFrames * (notes.size - 1)
        val out = ByteArray(frames * format.channels * 2)
        var at = 0
        notes.forEachIndexed { n, hz ->
            if (n > 0) at += gapFrames
            for (i in 0 until noteFrames) {
                // Soft edges, or each note starts and ends with a click.
                val edge = min(1.0, min(i, noteFrames - 1 - i).toDouble() / fadeFrames)
                val v = (sin(2 * PI * hz * i / format.rate) * AMPLITUDE * edge).toInt()
                repeat(format.channels) { c ->
                    val b = ((at + i) * format.channels + c) * 2
                    out[b] = v.toByte()
                    out[b + 1] = (v shr 8).toByte()
                }
            }
            at += noteFrames
        }
        return out
    }

    private const val LOW_HZ = 660.0
    private const val HIGH_HZ = 880.0
    private const val NOTE_MS = 90
    private const val GAP_MS = 30
    private const val FADE_MS = 8
    /** About a third of full scale: heard over the road, not startling. */
    private const val AMPLITUDE = 10_000.0
}
