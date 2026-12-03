package net.prototux.aare.video

import android.content.Context
import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Environment
import net.prototux.aare.DiagLog
import java.io.File
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Saves the car screen's video, exactly as it's sent to the car, to an MP4 in AARE's own folder
 * (Android/data/net.prototux.aare/files/Movies, no permission needed): for demos and bug reports.
 * Fed by [VideoEncoder] on its thread; one file per encoder run. A developer setting, off by default.
 */
class CarScreenRecorder(context: Context) {
    private val app = context.applicationContext
    private val file: File = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir,
        "car-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".mp4")
    private var muxer: MediaMuxer? = null
    private var track = -1
    private var firstUs = -1L
    private var failed = false

    /** The encoder's output format, with the codec config: starts the file. */
    private fun begin(format: MediaFormat) {
        if (muxer != null || failed) return
        runCatching {
            file.parentFile?.mkdirs()
            val m = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            track = m.addTrack(format)
            m.start()
            muxer = m
            DiagLog.add("car screen recording: ${file.name}")
        }.onFailure { fail("couldn't start (${it.message})") }
    }

    /**
     * One encoded frame; [data] is read from its position, which is left as it was. [format] is the
     * encoder's output format (with its codec config), asked for once, at the first key frame.
     */
    fun onFrame(data: ByteBuffer, info: MediaCodec.BufferInfo, format: () -> MediaFormat) {
        if (failed) return
        if (muxer == null) {
            if (info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME == 0) return
            begin(format())
        }
        val m = muxer ?: return
        val key = info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0
        if (firstUs < 0) { if (!key) return; firstUs = info.presentationTimeUs }
        val out = MediaCodec.BufferInfo().apply {
            set(0, info.size, (info.presentationTimeUs - firstUs).coerceAtLeast(0), info.flags)
        }
        runCatching { m.writeSampleData(track, data.duplicate(), out) }.onFailure { fail("stopped (${it.message})") }
    }

    fun stop() {
        val m = muxer ?: return
        muxer = null
        runCatching { m.stop() }
        runCatching { m.release() }
        if (failed) return
        val size = file.length() / 1024
        // Off the encoder's thread: a long video takes a while to copy.
        kotlin.concurrent.thread(name = "aare-recording") {
            DiagLog.add("car screen recording saved: ${CaptureFolder.deliver(app, file, "video/mp4")} ($size KB)")
        }
    }

    private fun fail(why: String) {
        failed = true
        DiagLog.add("car screen recording $why")
        muxer?.let { m -> muxer = null; runCatching { m.release() } }
    }
}
