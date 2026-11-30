package net.prototux.aare.tts

import net.prototux.aare.aap.pcm.PcmFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ListenTonesTest {
    private fun sample(b: ByteArray, frame: Int, channels: Int = 1) =
        ((b[frame * channels * 2 + 1].toInt() shl 8) or (b[frame * channels * 2].toInt() and 0xff)).toShort().toInt()

    @Test fun lengthIsTwoNotesAndAGap() {
        val t = ListenTones.tone(PcmFormat(16_000, 1), start = true)
        assertEquals((16_000 * ListenTones.NOTE_MS / 1000 * 2 + 16_000 * ListenTones.GAP_MS / 1000) * 2, t.size)
    }

    @Test fun edgesAreSilentSoNoClick() {
        val t = ListenTones.tone(PcmFormat(16_000, 1), start = false)
        assertEquals(0, sample(t, 0))
        assertTrue(kotlin.math.abs(sample(t, t.size / 2 - 1)) < 200)
    }

    @Test fun stereoChannelsMatch() {
        val t = ListenTones.tone(PcmFormat(48_000, 2), start = true)
        for (f in listOf(100, 500, 2000)) assertEquals(sample(t, f, 2), ((t[f * 4 + 3].toInt() shl 8) or (t[f * 4 + 2].toInt() and 0xff)).toShort().toInt())
    }
}
