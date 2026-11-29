package net.prototux.aare.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.prototux.aare.R
import net.prototux.aare.ui.car.CarFocusVisibility
import net.prototux.aare.ui.car.carClickable
import net.prototux.aare.ui.car.rotaryArea
import kotlin.math.roundToInt

/** Where the floating window rests: a corner of the screen. Kept while AARE runs. */
internal object VideoFloatingPlace {
    var right by mutableStateOf(true)
    var bottom by mutableStateOf(true)
}

/**
 * The video in a small window floating over the car screen, after leaving the full player while it
 * plays ([VideoSession.Mode.FLOATING]). It sits in a corner; dragged, it follows the finger and
 * settles in the nearest corner, or, let go against the left or right edge, docks ([onDock]: into
 * a split pane beside the app, or the dashboard's video card) when it can.
 *
 * A tap (or the knob) brings up its buttons for a few seconds: close, play/pause and full screen;
 * a tap on the picture while they show opens the full player ([onExpand]). While driving the
 * picture is hidden, as on the full player, and the sound carries on.
 *
 * [insetStart], [insetEnd], [insetBottom]: room kept for the rail.
 */
@Composable
internal fun VideoFloating(
    driving: Boolean, onExpand: () -> Unit, onDock: () -> Boolean, modifier: Modifier,
    insetStart: Dp = 0.dp, insetEnd: Dp = 0.dp, insetBottom: Dp = 0.dp,
) {
    val session = VideoSession
    val item = session.item ?: return
    val scope = rememberCoroutineScope()
    var wokeAt by remember { mutableLongStateOf(System.nanoTime()) }
    var awake by remember { mutableStateOf(true) }
    LaunchedEffect(wokeAt) {
        awake = true
        delay(FLOAT_BUTTONS_MS)
        awake = false
    }
    // The knob or a key: show the buttons, so the focus has something to land on.
    LaunchedEffect(CarFocusVisibility.inputAt) { if (CarFocusVisibility.inputAt != 0L && CarFocusVisibility.keyInput) wokeAt = System.nanoTime() }
    // Shrinking in from the full player.
    val grow = remember { Animatable(0.6f) }
    LaunchedEffect(Unit) { grow.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 300f)) }

    BoxWithConstraints(modifier.fillMaxSize().padding(start = insetStart + MARGIN, end = insetEnd + MARGIN, top = MARGIN, bottom = insetBottom + MARGIN)) {
        val density = LocalDensity.current
        val w = (maxWidth * WIDTH_SHARE).coerceIn(MIN_WIDTH, MAX_WIDTH)
        val h = w / session.ratio.coerceIn(1f, 2.4f)
        val maxX = with(density) { (maxWidth - w).toPx() }
        val maxY = with(density) { (maxHeight - h).toPx() }
        fun rest() = Offset(if (VideoFloatingPlace.right) maxX else 0f, if (VideoFloatingPlace.bottom) maxY else 0f)
        val pos = remember { Animatable(rest(), Offset.VectorConverter) }
        LaunchedEffect(maxX, maxY) { pos.snapTo(rest()) }
        // How far the finger pushed on past the left (negative) or right edge, in pixels.
        var push by remember { mutableStateOf(0f) }

        Box(
            Modifier
                .offset { IntOffset(pos.value.x.roundToInt(), pos.value.y.roundToInt()) }
                .size(w, h)
                .graphicsLayer { scaleX = grow.value; scaleY = grow.value }
                .shadow(12.dp, RoundedCornerShape(16.dp))
                .clip(RoundedCornerShape(16.dp))
                .background(Color.Black)
                .rotaryArea(floating = true)
                .pointerInput(maxX, maxY) {
                    detectDragGestures(
                        onDragStart = { push = 0f },
                        onDrag = { change, amount ->
                            change.consume()
                            val x = pos.value.x + amount.x
                            push = when {
                                x < 0f -> minOf(push, 0f) + x
                                x > maxX -> maxOf(push, 0f) + (x - maxX)
                                else -> 0f
                            }
                            scope.launch { pos.snapTo(Offset(x.coerceIn(0f, maxX), (pos.value.y + amount.y).coerceIn(0f, maxY))) }
                        },
                        onDragEnd = {
                            val p = pos.value
                            if (kotlin.math.abs(push) > with(density) { DOCK_PUSH.toPx() } && onDock()) return@detectDragGestures
                            VideoFloatingPlace.right = p.x > maxX / 2
                            VideoFloatingPlace.bottom = p.y > maxY / 2
                            scope.launch { pos.animateTo(rest(), spring(dampingRatio = 0.75f, stiffness = 400f)) }
                        },
                    )
                },
        ) {
            if (driving) {
                Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.Movie, null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(32.dp))
                    Text(item.title, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            } else if (session.mode == VideoSession.Mode.FLOATING) {
                SessionPicture(VideoFit.FIT, 0, Modifier.fillMaxSize())
            }
            // The whole window: a tap wakes the buttons, the next opens the full player.
            Box(Modifier.fillMaxSize().carClickable(RoundedCornerShape(16.dp), highlight = false) { if (awake) onExpand() else wokeAt = System.nanoTime() })
            AnimatedVisibility(awake, enter = fadeIn() + scaleIn(initialScale = 0.9f), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))) {
                    SmallButton(Icons.Rounded.Close, stringResource(R.string.video_floating_close), Modifier.align(Alignment.TopEnd).padding(6.dp)) { session.close() }
                    SmallButton(Icons.Rounded.OpenInFull, stringResource(R.string.video_floating_expand), Modifier.align(Alignment.TopStart).padding(6.dp), onClick = onExpand)
                    Row(Modifier.align(Alignment.Center)) {
                        SmallButton(if (session.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            stringResource(if (session.playing) R.string.video_pause else R.string.video_play), size = 56.dp, filled = true) {
                            session.playPause()
                            wokeAt = System.nanoTime()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SmallButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier = Modifier, size: Dp = 44.dp, filled: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier.size(size).clip(CircleShape).background(if (filled) Color.White.copy(alpha = 0.9f) else Color.Black.copy(alpha = 0.5f)).carClickable(CircleShape, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = if (filled) Color.Black else Color.White, modifier = Modifier.size(size * 0.55f))
    }
}


private const val FLOAT_BUTTONS_MS = 3_000L
private const val WIDTH_SHARE = 0.3f
private val MIN_WIDTH = 240.dp
private val MAX_WIDTH = 420.dp
private val MARGIN = 16.dp
/** Pushed on this far past the left or right edge, then let go: docks. */
private val DOCK_PUSH = 56.dp

/**
 * The dashboard's video card. With the video docked here ([VideoSession.Mode.CARD]) it shows the
 * picture; a tap brings up the buttons for a few seconds, and a tap on the picture while they show
 * opens the full player ([onExpand]). With the video elsewhere (floating, or in the full player
 * beside another app), it shows the title, and a tap brings the video into the card. With nothing
 * playing it says so. Leaving the dashboard while the video is here, it floats on (or closes, paused).
 */
@Composable
internal fun VideoCard(driving: Boolean, onExpand: () -> Unit, modifier: Modifier) {
    val session = VideoSession
    androidx.compose.runtime.DisposableEffect(Unit) {
        session.cardsOnScreen++
        onDispose {
            session.cardsOnScreen--
            if (session.mode == VideoSession.Mode.CARD) {
                if (session.wantsToPlay) session.mode = VideoSession.Mode.FLOATING else session.close()
            }
        }
    }
    val item = session.item
    var wokeAt by remember { mutableLongStateOf(System.nanoTime()) }
    var awake by remember { mutableStateOf(true) }
    LaunchedEffect(wokeAt) {
        awake = true
        delay(FLOAT_BUTTONS_MS)
        awake = false
    }
    LaunchedEffect(CarFocusVisibility.inputAt) { if (CarFocusVisibility.inputAt != 0L && CarFocusVisibility.keyInput) wokeAt = System.nanoTime() }
    val here = item != null && session.mode == VideoSession.Mode.CARD
    Box(modifier.fillMaxSize().background(Color.Black)) {
        when {
            item == null -> Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.Movie, null, tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(32.dp))
                Text(stringResource(R.string.dash_video_none), color = Color.White.copy(alpha = 0.7f))
            }
            here && !driving -> SessionPicture(VideoFit.FIT, 0, Modifier.fillMaxSize())
            else -> Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.Movie, null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(32.dp))
                Text(item.title, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (item != null) {
            Box(Modifier.fillMaxSize().carClickable(RoundedCornerShape(16.dp), highlight = false) {
                when {
                    !here -> { session.mode = VideoSession.Mode.CARD; wokeAt = System.nanoTime() }
                    awake -> onExpand()
                    else -> wokeAt = System.nanoTime()
                }
            })
            if (here) AnimatedVisibility(awake, enter = fadeIn() + scaleIn(initialScale = 0.9f), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))) {
                    SmallButton(Icons.Rounded.Close, stringResource(R.string.video_floating_close), Modifier.align(Alignment.TopEnd).padding(6.dp)) { session.close() }
                    SmallButton(Icons.Rounded.OpenInFull, stringResource(R.string.video_floating_expand), Modifier.align(Alignment.TopStart).padding(6.dp), onClick = onExpand)
                    SmallButton(if (session.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        stringResource(if (session.playing) R.string.video_pause else R.string.video_play), Modifier.align(Alignment.Center), size = 56.dp, filled = true) {
                        session.playPause()
                        wokeAt = System.nanoTime()
                    }
                }
            }
        }
    }
}
