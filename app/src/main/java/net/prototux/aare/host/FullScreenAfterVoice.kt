package net.prototux.aare.host

/**
 * The full-screen visualizer makes way for a voice input (the assistant, voice typing), which
 * pauses the music and often opens its own screen, and comes back after it: once the voice is
 * done, the music plays again and the car shows the screen it was open on. Going anywhere else
 * after the voice, or [WINDOW_MS] passing, forgets it. [S] is the car's screen. Main thread.
 */
internal class FullScreenAfterVoice<S : Any> {
    private var openOn: S? = null
    private var voice = false
    private var endScreen: S? = null
    private var endedAt = 0L

    /** The mic opened. [fullScreenOn]: the screen the full screen was open on, or null if it wasn't. */
    fun voiceStarted(fullScreenOn: S?) {
        // A voice right after another (the mic closing and opening again) keeps the first one's screen.
        if (!voice && fullScreenOn != null) openOn = fullScreenOn
        voice = true
    }

    /** The voice is done (the mic stayed closed), with the car on [screen]. */
    fun voiceEnded(screen: S, nowMs: Long) {
        if (!voice) return
        voice = false
        endScreen = screen
        endedAt = nowMs
    }

    /** Whether to open the full screen again now, with the car on [screen]; true only once. */
    fun shouldReopen(screen: S, playing: Boolean, nowMs: Long): Boolean {
        val on = openOn ?: return false
        if (voice) return false
        if (nowMs - endedAt > WINDOW_MS || (screen != on && screen != endScreen)) { openOn = null; return false }
        if (screen != on || !playing) return false
        openOn = null
        return true
    }

    companion object {
        const val WINDOW_MS = 30_000L
    }
}
