package net.prototux.aare.media

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaOpenFocusTest {

    @Test
    fun rotaryKnobOpensNowPlayingForPausedTrackOnFreshOpen() {
        assertTrue(
            shouldOpenNowPlaying(
                opened = false,
                hasInfo = true,
                playing = false,
                rotary = true,
                keyInput = true,
                view = MediaView.BROWSE,
                hasStack = false,
                knobUnmoved = true,
            )
        )
    }

    @Test
    fun touchAndDpadStayInBrowseWhenPaused() {
        // Touch-only head unit
        assertFalse(
            shouldOpenNowPlaying(
                opened = false, hasInfo = true, playing = false,
                rotary = false, keyInput = false, view = MediaView.BROWSE, hasStack = false, knobUnmoved = true,
            )
        )
        // Touch input on a rotary car
        assertFalse(
            shouldOpenNowPlaying(
                opened = false, hasInfo = true, playing = false,
                rotary = true, keyInput = false, view = MediaView.BROWSE, hasStack = false, knobUnmoved = true,
            )
        )
        // D-pad-only head unit (no rotary knob)
        assertFalse(
            shouldOpenNowPlaying(
                opened = false, hasInfo = true, playing = false,
                rotary = false, keyInput = true, view = MediaView.BROWSE, hasStack = false, knobUnmoved = true,
            )
        )
    }

    @Test
    fun playingTrackOpensNowPlayingOnAnyInputMode() {
        assertTrue(
            shouldOpenNowPlaying(
                opened = false, hasInfo = true, playing = true,
                rotary = false, keyInput = false, view = MediaView.BROWSE, hasStack = false, knobUnmoved = true,
            )
        )
        assertTrue(
            shouldOpenNowPlaying(
                opened = false, hasInfo = true, playing = true,
                rotary = false, keyInput = true, view = MediaView.BROWSE, hasStack = false, knobUnmoved = true,
            )
        )
        assertTrue(
            shouldOpenNowPlaying(
                opened = false, hasInfo = true, playing = true,
                rotary = true, keyInput = true, view = MediaView.BROWSE, hasStack = false, knobUnmoved = true,
            )
        )
    }

    @Test
    fun doesNotOpenNowPlayingWithoutTrackOrAfterUserActed() {
        // Still connecting (no track metadata yet)
        assertFalse(
            shouldOpenNowPlaying(
                opened = false, hasInfo = false, playing = false,
                rotary = true, keyInput = true, view = MediaView.BROWSE, hasStack = false, knobUnmoved = true,
            )
        )
        // Already handled initial open
        assertFalse(
            shouldOpenNowPlaying(
                opened = true, hasInfo = true, playing = false,
                rotary = true, keyInput = true, view = MediaView.BROWSE, hasStack = false, knobUnmoved = true,
            )
        )
        // User navigated into a browse subfolder
        assertFalse(
            shouldOpenNowPlaying(
                opened = false, hasInfo = true, playing = false,
                rotary = true, keyInput = true, view = MediaView.BROWSE, hasStack = true, knobUnmoved = true,
            )
        )
        // Driver turned or tilted the knob elsewhere while waiting for a paused app to connect
        assertFalse(
            shouldOpenNowPlaying(
                opened = false, hasInfo = true, playing = false,
                rotary = true, keyInput = true, view = MediaView.BROWSE, hasStack = false, knobUnmoved = false,
            )
        )
    }

    @Test
    fun focusesPlayPauseOnlyOnRotaryKeyInputWhenTrackReadyAndKnobUnmoved() {
        assertTrue(
            shouldFocusPlayPause(
                rotary = true, keyInput = true, hasInfo = true,
                alreadyFocused = false, openedAtMove = 10, knobMoves = 10,
            )
        )
        // Touch-only or touch mode
        assertFalse(shouldFocusPlayPause(rotary = false, keyInput = false, hasInfo = true, alreadyFocused = false, openedAtMove = 10, knobMoves = 10))
        assertFalse(shouldFocusPlayPause(rotary = true, keyInput = false, hasInfo = true, alreadyFocused = false, openedAtMove = 10, knobMoves = 10))
        // D-pad-only
        assertFalse(shouldFocusPlayPause(rotary = false, keyInput = true, hasInfo = true, alreadyFocused = false, openedAtMove = 10, knobMoves = 10))
        // No track info yet (no play/pause button rendered)
        assertFalse(shouldFocusPlayPause(rotary = true, keyInput = true, hasInfo = false, alreadyFocused = false, openedAtMove = 10, knobMoves = 10))
        // Already focused once
        assertFalse(shouldFocusPlayPause(rotary = true, keyInput = true, hasInfo = true, alreadyFocused = true, openedAtMove = 10, knobMoves = 10))
        // Driver moved the knob before play/pause became ready
        assertFalse(shouldFocusPlayPause(rotary = true, keyInput = true, hasInfo = true, alreadyFocused = false, openedAtMove = 10, knobMoves = 11))
    }

    @Test
    fun claimsBrowseFocusOnceWhenSlowAppFinishesLoadingOnRotary() {
        assertTrue(
            shouldClaimBrowseFocus(
                rotary = true, keyInput = true, hasFocusable = true,
                screenHasFocus = false, alreadyClaimed = false, openedAtMove = 5, knobMoves = 5,
            )
        )
        // Already focused inside the screen
        assertFalse(
            shouldClaimBrowseFocus(
                rotary = true, keyInput = true, hasFocusable = true,
                screenHasFocus = true, alreadyClaimed = false, openedAtMove = 5, knobMoves = 5,
            )
        )
        // Already claimed once
        assertFalse(
            shouldClaimBrowseFocus(
                rotary = true, keyInput = true, hasFocusable = true,
                screenHasFocus = false, alreadyClaimed = true, openedAtMove = 5, knobMoves = 5,
            )
        )
        // Driver turned/tilted the knob elsewhere while loading
        assertFalse(
            shouldClaimBrowseFocus(
                rotary = true, keyInput = true, hasFocusable = true,
                screenHasFocus = false, alreadyClaimed = false, openedAtMove = 5, knobMoves = 6,
            )
        )
        // Touch and D-pad unchanged
        assertFalse(
            shouldClaimBrowseFocus(
                rotary = false, keyInput = true, hasFocusable = true,
                screenHasFocus = false, alreadyClaimed = false, openedAtMove = 5, knobMoves = 5,
            )
        )
        assertFalse(
            shouldClaimBrowseFocus(
                rotary = true, keyInput = false, hasFocusable = true,
                screenHasFocus = false, alreadyClaimed = false, openedAtMove = 5, knobMoves = 5,
            )
        )
    }
}
