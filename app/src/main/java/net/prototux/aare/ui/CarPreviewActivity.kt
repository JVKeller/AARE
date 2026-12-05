package net.prototux.aare.ui

import android.content.pm.ActivityInfo
import android.os.Bundle
import android.view.WindowManager
import android.util.DisplayMetrics
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.ui.car.DashLayoutStore
import net.prototux.aare.ui.car.HeadUnitKey
import net.prototux.aare.ui.theme.PhoneTheme
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import net.prototux.aare.Settings
import net.prototux.aare.audio.MicRouter
import net.prototux.aare.host.CarRuntime
import net.prototux.aare.media.MediaHub
import net.prototux.aare.ui.car.CarScreen

/**
 * The car screen on the phone itself, without a car: to try apps, check the layout, or use
 * the phone as a car display. Hosted apps get the phone's microphone.
 *
 * As a car it knows (a pick when there are several): laid out at that car's screen size in dp,
 * with that car's layouts, then drawn smaller to fit the phone, so cards and text wrap as they do
 * in the car. Fits any window, so it works in a pop-up or split-screen window too.
 */
class CarPreviewActivity : ComponentActivity() {
    private lateinit var runtime: CarRuntime
    private val mic = MicRouter({ null }, {})

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val settings = Settings(this)
        runtime = CarRuntime(this, lifecycleScope, settings, MediaHub(this, lifecycleScope), primary = false)
        runtime.ui.preview = true
        val dm = resources.displayMetrics
        runtime.densityDpi = dm.densityDpi
        runtime.screenWidthDp = (dm.widthPixels / dm.density).toInt()
        runtime.screenHeightDp = (dm.heightPixels / dm.density).toInt()
        runtime.microphone = { sink, stopped -> mic.open(sink, stopped) }
        val cars = DashLayoutStore.fromJson(settings.dashboardLayouts).knownHeadUnits()
        runtime.start()
        setContent {
            // No car known: the phone's own size, as before. One: that car. Several: ask.
            var car by remember { mutableStateOf(cars.singleOrNull()) }
            var asking by remember { mutableStateOf(cars.size > 1) }
            LaunchedEffect(car) { car?.let(::actAs) }
            Box(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding(), contentAlignment = Alignment.Center) {
                val target = car
                if (target == null) {
                    runtime.Root(Modifier.fillMaxSize())
                } else {
                    CarSized(target) { runtime.Root(it) }
                }
            }
            if (asking) {
                PhoneTheme(dark = isSystemInDarkTheme()) {
                    PreviewAsDialog(cars, onPick = { car = it; asking = false }, onPhone = { asking = false })
                }
            }
        }
        // Through the dispatcher: with predictive back (targetSdk 36+ on Android 16) onBackPressed
        // is no longer called. Back walks the car screen back to the dashboard, then leaves.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (runtime.ui.screen == CarScreen.Dashboard) finish() else runtime.back()
            }
        })
    }

    /** The car screen takes [car]'s name and size, so its layouts and sizes apply. */
    private fun actAs(car: HeadUnitKey) {
        runtime.ui.headUnitName = car.headUnitName
        runtime.screenWidthDp = car.widthDp
        runtime.screenHeightDp = car.heightDp
        // Hosted apps draw at the car's usual density; the whole screen is scaled down after.
        runtime.densityDpi = DisplayMetrics.DENSITY_DEFAULT
    }

    override fun onDestroy() {
        mic.shutdown()
        runtime.stop()
        super.onDestroy()
    }
}

/**
 * [content] laid out at [car]'s screen size in dp, then drawn as large as fits here: a density
 * scaled by the fit, so every dp, text size included, shrinks alike and wraps as on the car.
 */
@Composable
private fun CarSized(car: HeadUnitKey, content: @Composable (Modifier) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val fit = previewScale(maxWidth.value, maxHeight.value, car.widthDp, car.heightDp)
        val d = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(d.density * fit, d.fontScale)) {
            content(Modifier.size(car.widthDp.dp, car.heightDp.dp))
        }
    }
}

/** How much smaller (or larger) a [carW] x [carH] dp screen draws to fit [availW] x [availH] dp. */
internal fun previewScale(availW: Float, availH: Float, carW: Int, carH: Int): Float =
    if (carW <= 0 || carH <= 0 || availW <= 0f || availH <= 0f) 1f else minOf(availW / carW, availH / carH)

@Composable
private fun PreviewAsDialog(cars: List<HeadUnitKey>, onPick: (HeadUnitKey) -> Unit, onPhone: () -> Unit) {
    AlertDialog(
        onDismissRequest = onPhone,
        title = { Text(stringResource(R.string.car_preview_as_title)) },
        text = {
            Column {
                for (car in cars) {
                    Text(stringResource(R.string.car_preview_as_car, car.headUnitName.trim(), car.widthDp, car.heightDp),
                        Modifier.fillMaxWidth().clickable { onPick(car) }.padding(vertical = 14.dp), style = MaterialTheme.typography.bodyLarge)
                }
                Text(stringResource(R.string.car_preview_as_phone),
                    Modifier.fillMaxWidth().clickable(onClick = onPhone).padding(vertical = 14.dp), style = MaterialTheme.typography.bodyLarge)
            }
        },
        confirmButton = {},
    )
}
