package net.prototux.aare.aap.pcm

/** 16-bit little-endian PCM, the only encoding the car's audio channels take. */
data class PcmFormat(val rate: Int, val channels: Int) {
    init { require(rate > 0 && channels in 1..2) { "unsupported PCM format $rate Hz x $channels" } }

    val bytesPerFrame: Int get() = 2 * channels

    /** Playing time of [bytes] of this format, in nanoseconds. */
    fun nanosFor(bytes: Int): Long = bytes.toLong() / bytesPerFrame * 1_000_000_000L / rate

    /** Whole frames of this format lasting about [millis]. */
    fun bytesFor(millis: Int): Int = rate.toLong().times(millis).div(1000).toInt() * bytesPerFrame
}
