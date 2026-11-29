package net.prototux.aare.player

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.prototux.aare.DiagLog
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.media.formatTime

/**
 * The one video on the car screen, shared by the views that can show it: the full player
 * ([VideoPlayerScreen], full screen or in a split pane), the floating window ([VideoFloating]) and
 * the dashboard's video card. [mode] says which of them has the picture; the others show what's
 * playing without it. It outlives the full player, so leaving that while the video plays carries
 * on in the floating window, and the picture moves between the views without starting again.
 *
 * Closing it ([close]) keeps the video's place ([VideosMemory]) and frees the player. Main thread.
 */
@androidx.annotation.OptIn(UnstableApi::class)
internal object VideoSession {
    enum class Mode { FULL, FLOATING, CARD }

    var item by mutableStateOf<VideoItem?>(null)
        private set
    var player by mutableStateOf<ExoPlayer?>(null)
        private set
    var mode by mutableStateOf(Mode.FULL)
    var playing by mutableStateOf(false)
        private set
    /** Width over height of the picture. */
    var ratio by mutableFloatStateOf(16f / 9f)
        private set
    var position by mutableLongStateOf(0L)
        private set
    var duration by mutableLongStateOf(0L)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var buffering by mutableStateOf(true)
        private set
    /** Bumped when the video reaches its end, so the views bring their controls up. */
    var ended by mutableIntStateOf(0)
        private set

    /** Dashboard video cards on screen now: the floating window can dock into one. */
    var cardsOnScreen by mutableIntStateOf(0)

    private var scope: CoroutineScope? = null
    private var listener: Player.Listener? = null
    /** A Jellyfin re-encode to stop on the server when the video closes. */
    private var stopEncoding: (() -> Unit)? = null

    /** Plays [item], or keeps playing it if it's the one already open. */
    fun open(context: Context, item: VideoItem, settings: Settings) {
        if (this.item?.uri == item.uri && player != null) return
        close()
        val p = CarVideoPlayer.create(context)
        val appContext = context.applicationContext
        this.item = item
        player = p
        playing = false
        ratio = 16f / 9f
        position = 0L
        duration = 0L
        error = null
        buffering = true
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) ratio = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
            }
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING || state == Player.STATE_IDLE
                if (state == Player.STATE_READY) duration = p.duration.coerceAtLeast(0L)
                if (state == Player.STATE_ENDED) ended++
            }
            override fun onPlayerError(e: PlaybackException) {
                // Live, paused for long enough that the server dropped what was paused on: back to live.
                if (item.live && e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                    DiagLog.add("car video: fell behind the live stream, back to live")
                    p.seekToDefaultPosition()
                    p.prepare()
                    return
                }
                error = e.errorCodeName
            }
        }
        p.addListener(l)
        listener = l
        CarPlayerAudio.setActive(true)
        DiagLog.add("car video: playing ${item.title}")
        CarVideoPlayer.syncMs = settings.videoSyncMs
        val s = MainScope()
        scope = s
        s.launch { prepare(appContext, p, item, settings) }
        // On the phone's speaker only when no car takes the sound.
        s.launch { CarPlayerAudio.toCar.collect { p.volume = if (it) 0f else 1f } }
        s.launch {
            while (true) {
                position = p.currentPosition.coerceAtLeast(0L)
                if (p.duration > 0) duration = p.duration
                delay(500)
            }
        }
    }

    /** What to play: the URI, or for Jellyfin what the server says (the file, a re-encode, or a live channel's stream). */
    private suspend fun prepare(context: Context, p: ExoPlayer, item: VideoItem, settings: Settings) {
        var url = item.uri
        var hls = false
        var headers: Map<String, String>? = null
        val id = item.jellyfinId
        val liveId = item.liveChannelId
        val account = if (id != null || liveId != null) JellyfinAccount.load(settings) else null
        if (liveId != null) {
            if (account == null) { error = context.getString(R.string.videos_jellyfin_not_set_up); return }
            val client = JellyfinClient(account)
            headers = client.playbackHeaders()
            val opened = withContext(Dispatchers.IO) {
                runCatching { client.openLiveStream(liveId, settings.jellyfinMaxKbps, java.util.Locale.getDefault().isO3Language) }
            }
            val st = opened.getOrElse { e ->
                DiagLog.add("car video: Jellyfin couldn't open the channel: ${e.message}")
                error = if (e is PlainHttpRefused) e.userMessage(context) else e.message ?: e.javaClass.simpleName
                return
            }
            // Closed with the video: an IPTV account often allows only one or two streams at once.
            stopEncoding = { client.closeLiveStream(st) }
            url = st.url
            hls = true
            LiveTvMemory.played(settings, liveId)
            DiagLog.add("car video: Jellyfin, ${st.note}")
        } else if (id != null && account != null) {
            val client = JellyfinClient(account)
            headers = client.playbackHeaders()
            val streamResult = withContext(Dispatchers.IO) {
                runCatching { client.stream(id, settings.jellyfinMaxKbps, java.util.Locale.getDefault().isO3Language) }
            }
            val refusal = streamResult.exceptionOrNull() as? PlainHttpRefused
            if (refusal != null) {
                error = refusal.userMessage(context)
                return
            }
            streamResult
                .onSuccess { st ->
                    url = st.url
                    hls = st.playSessionId != null
                    DiagLog.add("car video: Jellyfin, ${st.note}")
                    st.playSessionId?.let { session -> stopEncoding = { runCatching { client.stopEncoding(session) } } }
                }
                .onFailure { DiagLog.add("car video: Jellyfin didn't say how to play it (${it.message}), playing the file as it is") }
            val urlCheck = withContext(Dispatchers.IO) {
                runCatching { HomeNetwork.requireHomeAddress(java.net.URL(url), account.allowLanHttp) }
            }
            val urlRefusal = urlCheck.exceptionOrNull() as? PlainHttpRefused
            if (urlRefusal != null) {
                error = urlRefusal.userMessage(context)
                return
            }
        }
        if (player !== p) return
        val media = MediaItem.Builder().setUri(url).setMediaMetadata(MediaMetadata.Builder().setTitle(item.title).build())
        if (hls) media.setMimeType(MimeTypes.APPLICATION_M3U8)
        val h = headers
        if (h != null) {
            // Jellyfin: every request (playlists, segments, the file) carries the sign-in.
            val http = DefaultHttpDataSource.Factory().setDefaultRequestProperties(h)
            p.setMediaSource(DefaultMediaSourceFactory(http).createMediaSource(media.build()))
        } else p.setMediaItem(media.build())
        val resume = if (item.live) 0L else VideosMemory.resumeAt(item.uri)
        if (resume > 0) {
            p.seekTo(resume)
            DiagLog.add("car video: carrying on from ${formatTime(resume)}")
        }
        p.prepare()
        p.playWhenReady = item.live || VideosMemory.wasPlaying(item.uri)
    }

    /** Stops the video, keeping its place, and frees the player. */
    fun close() {
        val p = player ?: return
        val it = item
        scope?.cancel()
        scope = null
        // Only once it started: a video closed while its stream was still being asked for keeps its place.
        if (it != null && p.currentMediaItem != null && !it.live) VideosMemory.save(it.uri, p.currentPosition, p.duration, p.playWhenReady, p.playbackState == Player.STATE_ENDED)
        listener?.let(p::removeListener)
        listener = null
        p.release()
        stopEncoding?.let { stop -> Thread(stop, "jellyfin-stop").start() }
        stopEncoding = null
        CarPlayerAudio.setActive(false)
        CarPlayerAudio.setPlaying(false)
        player = null
        item = null
        playing = false
        mode = Mode.FULL
        DiagLog.add("car video: closed")
    }

    /** Whether the video is meant to play (playing, or about to once it has loaded). */
    val wantsToPlay: Boolean get() = player?.playWhenReady == true && player?.playbackState != Player.STATE_ENDED

    fun playPause() {
        val p = player ?: return
        if (p.playbackState == Player.STATE_ENDED) p.seekTo(0)
        // Held back by another app's sound (the keyboard's voice typing can keep it for a minute):
        // play means play, so take the phone's audio focus back instead of toggling.
        if (CarVideoPlayer.heldBack(p)) CarVideoPlayer.retakeFocus(p)
        else {
            // Live: play again means now, not where it was paused.
            if (item?.live == true && !p.playWhenReady) p.seekToDefaultPosition()
            p.playWhenReady = !p.playWhenReady
        }
    }

    fun pause() { player?.playWhenReady = false }

    /** Seeks to [ms] from the start, within the video. */
    fun seekTo(ms: Long) {
        val p = player ?: return
        if (item?.live == true) return
        val d = p.duration
        val to = ms.coerceAtLeast(0L).let { if (d > 0) it.coerceAtMost(d) else it }
        p.seekTo(to)
        position = to
    }

    /** Seeks [ms] forward (back if negative). */
    fun seekBy(ms: Long) { player?.let { seekTo(it.currentPosition + ms) } }
}
