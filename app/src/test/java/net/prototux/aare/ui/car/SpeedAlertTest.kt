package net.prototux.aare.ui.car

import org.junit.Assert.assertEquals
import org.junit.Test

class SpeedAlertTest {

    private fun mph(v: Float) = v / SpeedUnit.MPH.perMps
    private fun kmh(v: Float) = v / SpeedUnit.KMH.perMps

    @Test
    fun unknownOrInvalidInputsAreNormal() {
        assertEquals(SpeedAlert.NORMAL, speedAlert(null, mph(55f), SpeedUnit.MPH))
        assertEquals(SpeedAlert.NORMAL, speedAlert(mph(70f), null, SpeedUnit.MPH))
        assertEquals(SpeedAlert.NORMAL, speedAlert(mph(70f), 0f, SpeedUnit.MPH))
        assertEquals(SpeedAlert.NORMAL, speedAlert(mph(70f), -5f, SpeedUnit.MPH))
        assertEquals(SpeedAlert.NORMAL, speedAlert(Float.NaN, mph(55f), SpeedUnit.MPH))
        assertEquals(SpeedAlert.NORMAL, speedAlert(mph(70f), Float.POSITIVE_INFINITY, SpeedUnit.MPH))
        assertEquals(SpeedAlert.NORMAL, speedAlertInUnit(null, 55f))
        assertEquals(SpeedAlert.NORMAL, speedAlertInUnit(70f, null))
        assertEquals(SpeedAlert.NORMAL, speedAlertInUnit(70f, 0f))
    }

    @Test
    fun mphThresholds() {
        val limit = mph(55f)
        assertEquals(SpeedAlert.NORMAL, speedAlert(mph(40f), limit, SpeedUnit.MPH))
        assertEquals(SpeedAlert.NORMAL, speedAlert(mph(55f), limit, SpeedUnit.MPH))
        assertEquals(SpeedAlert.WARN, speedAlert(mph(55.1f), limit, SpeedUnit.MPH))
        assertEquals(SpeedAlert.WARN, speedAlert(mph(56f), limit, SpeedUnit.MPH))
        assertEquals(SpeedAlert.WARN, speedAlert(mph(65f), limit, SpeedUnit.MPH))
        assertEquals(SpeedAlert.WARN, speedAlert(mph(65.9f), limit, SpeedUnit.MPH))
        assertEquals(SpeedAlert.OVER, speedAlert(mph(66f), limit, SpeedUnit.MPH))
        assertEquals(SpeedAlert.OVER, speedAlert(mph(80f), limit, SpeedUnit.MPH))
    }

    @Test
    fun kmhThresholds() {
        val limit = kmh(50f)
        assertEquals(SpeedAlert.NORMAL, speedAlert(kmh(49.5f), limit, SpeedUnit.KMH))
        assertEquals(SpeedAlert.NORMAL, speedAlert(kmh(50f), limit, SpeedUnit.KMH))
        assertEquals(SpeedAlert.WARN, speedAlert(kmh(50.1f), limit, SpeedUnit.KMH))
        assertEquals(SpeedAlert.WARN, speedAlert(kmh(60f), limit, SpeedUnit.KMH))
        assertEquals(SpeedAlert.WARN, speedAlert(kmh(60.9f), limit, SpeedUnit.KMH))
        assertEquals(SpeedAlert.OVER, speedAlert(kmh(61f), limit, SpeedUnit.KMH))
        assertEquals(SpeedAlert.OVER, speedAlert(kmh(90f), limit, SpeedUnit.KMH))
    }

    @Test
    fun thresholdsFollowDisplayedUnit() {
        // 10 mph over (~16.09 km/h over): yellow in mph, red in km/h.
        val limitMps = mph(55f)
        val speedMps = mph(65f)
        assertEquals(SpeedAlert.WARN, speedAlert(speedMps, limitMps, SpeedUnit.MPH))
        assertEquals(SpeedAlert.OVER, speedAlert(speedMps, limitMps, SpeedUnit.KMH))

        // 10 km/h over (~6.21 mph over): yellow in both units; 11 km/h over (~6.84 mph over): red in km/h, yellow in mph.
        val kmLimitMps = kmh(80f)
        val kmOver11Mps = kmh(91f)
        assertEquals(SpeedAlert.OVER, speedAlert(kmOver11Mps, kmLimitMps, SpeedUnit.KMH))
        assertEquals(SpeedAlert.WARN, speedAlert(kmOver11Mps, kmLimitMps, SpeedUnit.MPH))
    }

    @Test
    fun inUnitHelperMatchesSameRules() {
        assertEquals(SpeedAlert.NORMAL, speedAlertInUnit(60f, 60f))
        assertEquals(SpeedAlert.WARN, speedAlertInUnit(60.5f, 60f))
        assertEquals(SpeedAlert.WARN, speedAlertInUnit(70f, 60f))
        assertEquals(SpeedAlert.OVER, speedAlertInUnit(71f, 60f))
    }
}
