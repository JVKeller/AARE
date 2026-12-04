package net.prototux.aare.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class CarCaptureTest {
    private fun channels(argb: Int) = Triple((argb shr 16) and 0xff, (argb shr 8) and 0xff, argb and 0xff)

    @Test
    fun limitedRangeBlackAndWhite() {
        assertEquals(0xff000000.toInt(), yuvToArgb(16, 128, 128))
        // Below black clamps to black; white comes out within a step of 255 (integer maths).
        assertEquals(0xff000000.toInt(), yuvToArgb(0, 128, 128))
        val (r, g, b) = channels(yuvToArgb(235, 128, 128))
        assertTrue("white was $r,$g,$b", r >= 254 && g >= 254 && b >= 254)
        assertEquals(0xff, yuvToArgb(235, 128, 128) ushr 24)
    }

    @Test
    fun primaryColoursComeOutNearlyPure() {
        // BT.601 limited-range red, green and blue.
        fun near(expected: Triple<Int, Int, Int>, argb: Int) {
            val got = channels(argb)
            listOf(expected.first to got.first, expected.second to got.second, expected.third to got.third).forEach { (e, a) ->
                assertTrue("expected $expected, got $got", kotlin.math.abs(e - a) <= 3)
            }
        }
        near(Triple(255, 0, 0), yuvToArgb(81, 90, 240))
        near(Triple(0, 255, 0), yuvToArgb(145, 54, 34))
        near(Triple(0, 0, 255), yuvToArgb(41, 240, 110))
    }

    @Test
    fun treeLabels() {
        assertEquals("Movies/AARE", treeLabel("primary:Movies/AARE"))
        assertEquals("DCIM", treeLabel("1234-5678:DCIM"))
        assertEquals("primary", treeLabel("primary:"))
        assertEquals("downloads", treeLabel("downloads"))
    }

    @Test
    fun fileNamesCarryMillisecondsSoTheyDontCollide() {
        val now = Date()
        val name = captureFileName("png", now)
        assertTrue(name, Regex("""car-\d{8}-\d{6}-\d{3}\.png""").matches(name))
        assertNotEquals(name, captureFileName("png", Date(now.time + 1)))
        assertTrue(captureFileName("mp4", now).endsWith(".mp4"))
    }
}
