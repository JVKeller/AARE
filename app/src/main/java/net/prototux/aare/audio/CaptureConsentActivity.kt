package net.prototux.aare.audio

import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import net.prototux.aare.DiagLog
import net.prototux.aare.Settings
import net.prototux.aare.service.ProjectionService

/**
 * Takes the screen-capture consent back when a car connects, with nothing on the phone: started by
 * [ProjectionService] only when Android gives the consent without asking
 * ([CaptureMethods.consentWithoutAsking]), so its dialog opens and closes by itself. Draws nothing.
 */
class CaptureConsentActivity : ComponentActivity() {
    private val consent = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val data = r.data
        if (r.resultCode == RESULT_OK && data != null) ProjectionService.giveAudioConsent(this, r.resultCode, data)
        else DiagLog.add("car audio: the screen-capture consent wasn't given back by itself")
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return
        val mpm = getSystemService(MediaProjectionManager::class.java)
        val keepNotifications = Settings(this).keepNotificationsWhileCapturing
        consent.launch(when {
            Build.VERSION.SDK_INT < 34 -> mpm.createScreenCaptureIntent()
            keepNotifications -> mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForUserChoice())
            else -> mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        })
    }
}
