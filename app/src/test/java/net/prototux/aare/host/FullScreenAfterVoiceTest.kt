package net.prototux.aare.host

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FullScreenAfterVoiceTest {
    private val v = FullScreenAfterVoice<String>()

    @Test fun comesBackOnceTheMusicPlaysAgain() {
        v.voiceStarted("player")
        assertFalse(v.shouldReopen("player", playing = false, nowMs = 100))
        v.voiceEnded("player", 1_000)
        assertFalse(v.shouldReopen("player", playing = false, nowMs = 1_500))
        assertTrue(v.shouldReopen("player", playing = true, nowMs = 2_300))
        assertFalse(v.shouldReopen("player", playing = true, nowMs = 2_400))
    }

    @Test fun waitsForBackFromTheAssistantsScreen() {
        v.voiceStarted("player")
        v.voiceEnded("assistant", 1_000)
        assertFalse(v.shouldReopen("assistant", playing = true, nowMs = 2_000))
        assertTrue(v.shouldReopen("player", playing = true, nowMs = 5_000))
    }

    @Test fun goingElsewhereAfterTheVoiceForgetsIt() {
        v.voiceStarted("player")
        v.voiceEnded("assistant", 1_000)
        assertFalse(v.shouldReopen("home", playing = true, nowMs = 2_000))
        assertFalse(v.shouldReopen("player", playing = true, nowMs = 3_000))
    }

    @Test fun notAfterTheWindow() {
        v.voiceStarted("player")
        v.voiceEnded("player", 1_000)
        assertFalse(v.shouldReopen("player", playing = true, nowMs = 1_000 + FullScreenAfterVoice.WINDOW_MS + 1))
    }

    @Test fun nothingWhenItWasntOpen() {
        v.voiceStarted(null)
        v.voiceEnded("player", 1_000)
        assertFalse(v.shouldReopen("player", playing = true, nowMs = 2_000))
    }

    @Test fun aSecondVoiceRightAfterKeepsTheFirstScreen() {
        v.voiceStarted("player")
        v.voiceStarted(null) // already closed for the first one
        v.voiceEnded("player", 1_000)
        assertTrue(v.shouldReopen("player", playing = true, nowMs = 2_000))
    }
}
