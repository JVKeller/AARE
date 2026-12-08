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
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.foundation.border
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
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
import androidx.compose.ui.focus.onFocusChanged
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

/** Where the floating window rests (a corner of the screen) and how big it is. Kept while AARE runs. */
internal object VideoFloatingPlace {
    var right by mutableStateOf(true)
    var bottom by mutableStateOf(true)
    /** 0 small, 1 medium, 2 large: see [SIZE_SHARES]. */
    var size by androidx.compose.runtime.mutableIntStateOf(1)

    /** The corner as 0..3: top left, top right, bottom right, bottom left (clockwise, as the knob turns). */
    var corner: Int
        get() = when { !bottom && !right -> 0; !bottom -> 1; right -> 2; else -> 3 }
        set(v) { right = v == 1 || v == 2; bottom = v >= 2 }
}

/**
 * The video in a small window floating over the car screen, after leaving the full player while it
 * plays ([VideoSession.Mode.FLOATING]). It sits in a corner; dragged, it follows the finger and
 * settles in the nearest corner, or, let go against the left or right edge, docks ([onDock]: into
 * a split pane beside the app, or the dashboard's video card) when it can.
 *
 * A tap brings up its buttons for a few seconds and doubles its size (as does the knob moving into
 * it); it shrinks back when they go. A tap on the picture while it's big opens the full player
 * ([onExpand]). While driving the picture is hidden, as on the full player, and the sound carries on.
 *
 * [insetStart], [insetEnd], [insetBottom]: room kept for the rail.
 */
@Composable
internal fun VideoFloating(
    driving: Boolean, onExpand: () -> Unit, onDock: () -> Boolean, modifier: Modifier,
    insetStart: Dp = 0.dp, insetEnd: Dp = 0.dp, insetBottom: Dp = 0.dp,
    /** Where it would dock now ("Beside the app", "Into the Video card"), or null when it can't. */
    dockLabel: String? = null,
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
    // Move mode (a long press, or the move button): the knob turns it from corner to corner and on
    // to docking, tilting up or down makes it bigger or smaller, and a press puts it there.
    var moving by remember { mutableStateOf(false) }
    // Big: tapped (until the buttons go) or the knob is in it.
    var tapped by remember { mutableStateOf(true) }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(awake) { if (!awake) tapped = false }
    val big = awake && (tapped || (focused && CarFocusVisibility.keyInput))
    var docking by remember { mutableStateOf(false) }
    fun finishMove() {
        moving = false
        if (docking) { docking = false; onDock() }
        wokeAt = System.nanoTime()
    }
    fun step(d: Int) {
        val stops = if (dockLabel != null) 5 else 4
        val at = if (docking) 4 else VideoFloatingPlace.corner
        val next = (at + d).mod(stops)
        docking = next == 4
        if (!docking) VideoFloatingPlace.corner = next
    }
    fun resize(d: Int) { VideoFloatingPlace.size = (VideoFloatingPlace.size + d).coerceIn(0, SIZE_SHARES.size - 1) }
    androidx.compose.runtime.DisposableEffect(moving) {
        if (!moving) return@DisposableEffect onDispose { }
        val handler: (androidx.compose.ui.input.key.KeyEvent) -> Boolean? = { e ->
            val down = e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown
            when (e.key) {
                androidx.compose.ui.input.key.Key.Tab -> { if (down) step(if (e.isShiftPressed) -1 else 1); true }
                androidx.compose.ui.input.key.Key.DirectionRight -> { if (down) step(1); true }
                androidx.compose.ui.input.key.Key.DirectionLeft -> { if (down) step(-1); true }
                androidx.compose.ui.input.key.Key.DirectionUp -> { if (down) resize(1); true }
                androidx.compose.ui.input.key.Key.DirectionDown -> { if (down) resize(-1); true }
                androidx.compose.ui.input.key.Key.DirectionCenter, androidx.compose.ui.input.key.Key.Enter,
                androidx.compose.ui.input.key.Key.NumPadEnter -> { if (!down) finishMove(); true }
                else -> null
            }
        }
        net.prototux.aare.ui.car.CarKnobCapture.handler = handler
        onDispose { if (net.prototux.aare.ui.car.CarKnobCapture.handler === handler) net.prototux.aare.ui.car.CarKnobCapture.handler = null }
    }
    // Left alone in move mode: it stays where it is.
    LaunchedEffect(moving, VideoFloatingPlace.corner, VideoFloatingPlace.size, docking) {
        if (!moving) return@LaunchedEffect
        delay(MOVE_IDLE_MS)
        moving = false
        docking = false
    }
    // Shrinking in from the full player.
    val grow = remember { Animatable(0.6f) }
    LaunchedEffect(Unit) { grow.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 300f)) }

    BoxWithConstraints(modifier.fillMaxSize().padding(start = insetStart + MARGIN, end = insetEnd + MARGIN, top = MARGIN, bottom = insetBottom + MARGIN)) {
        val density = LocalDensity.current
        val ratio = session.ratio.coerceIn(1f, 2.4f)
        // Never taller than the screen (a square video at Large on a wide, short screen), and the
        // minimum gives way on a narrow one.
        val maxRestW = minOf(maxWidth * 0.6f, maxHeight * ratio).coerceAtLeast(0.dp)
        val restW = (maxWidth * SIZE_SHARES[VideoFloatingPlace.size]).coerceIn(minOf(MIN_WIDTH, maxRestW), maxRestW)
        // Twice as wide when big, as far as the screen allows.
        val target = if (big && !moving) minOf(restW * 2, maxWidth * 0.75f, maxHeight * ratio) else restW
        val w by androidx.compose.animation.core.animateDpAsState(target, spring(dampingRatio = 0.8f, stiffness = 400f), label = "floatSize")
        val h = w / ratio
        // Never below 0: the size spring overshoots a little, and a drag's range must not be empty.
        val maxX = with(density) { (maxWidth - w).coerceAtLeast(0.dp).toPx() }
        val maxY = with(density) { (maxHeight - h).coerceAtLeast(0.dp).toPx() }
        fun rest() = Offset(if (VideoFloatingPlace.right) maxX else 0f, if (VideoFloatingPlace.bottom) maxY else 0f)
        val pos = remember { Animatable(rest(), Offset.VectorConverter) }
        var dragging by remember { mutableStateOf(false) }
        // Growing or shrinking keeps it in its corner; not under a finger, nor while gliding to another.
        LaunchedEffect(maxX, maxY) { if (!dragging && !pos.isRunning) pos.snapTo(rest()) }
        val dragMaxX by androidx.compose.runtime.rememberUpdatedState(maxX)
        val dragMaxY by androidx.compose.runtime.rememberUpdatedState(maxY)
        val dockNow by androidx.compose.runtime.rememberUpdatedState(onDock)
        // For the drag handler, which outlives this composition: reads the size as it is now.
        fun restNow() = Offset(if (VideoFloatingPlace.right) dragMaxX else 0f, if (VideoFloatingPlace.bottom) dragMaxY else 0f)
        // Moved by the knob: glide there, then settle where the size has got to meanwhile.
        LaunchedEffect(VideoFloatingPlace.corner) {
            pos.animateTo(restNow(), spring(dampingRatio = 0.8f, stiffness = 400f))
            pos.snapTo(restNow())
        }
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
                .border(if (moving) 3.dp else 0.dp, if (moving) androidx.compose.material3.MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(16.dp))
                .rotaryArea(floating = true)
                .onFocusChanged { focused = it.hasFocus }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { push = 0f; dragging = true },
                        onDragCancel = { dragging = false; scope.launch { pos.animateTo(restNow()); pos.snapTo(restNow()) } },
                        onDrag = { change, amount ->
                            change.consume()
                            val x = pos.value.x + amount.x
                            push = when {
                                x < 0f -> minOf(push, 0f) + x
                                x > dragMaxX -> maxOf(push, 0f) + (x - dragMaxX)
                                else -> 0f
                            }
                            scope.launch { pos.snapTo(Offset(x.coerceIn(0f, dragMaxX), (pos.value.y + amount.y).coerceIn(0f, dragMaxY))) }
                        },
                        onDragEnd = {
                            dragging = false
                            val p = pos.value
                            if (kotlin.math.abs(push) > with(density) { DOCK_PUSH.toPx() } && dockNow()) return@detectDragGestures
                            VideoFloatingPlace.right = p.x > dragMaxX / 2
                            VideoFloatingPlace.bottom = p.y > dragMaxY / 2
                            scope.launch { pos.animateTo(restNow(), spring(dampingRatio = 0.75f, stiffness = 400f)); pos.snapTo(restNow()) }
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
                // Over a map's surface wherever the window floats, see VideoFrame.
                SessionPicture(VideoFit.FIT, 0, Modifier.fillMaxSize(), overlay = true)
            }
            // The whole window: a tap wakes the buttons, the next opens the full player.
            Box(Modifier.fillMaxSize().carClickable(RoundedCornerShape(16.dp), highlight = false, onLongClick = { moving = true; docking = false }) {
                when {
                    moving -> finishMove()
                    big -> onExpand()
                    else -> { tapped = true; wokeAt = System.nanoTime() }
                }
            })
            if (moving) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f))) {
                    if (h >= MOVE_HINT_MIN_H) Text(if (docking) dockLabel.orEmpty() else stringResource(R.string.video_floating_move_hint),
                        color = Color.White, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                        modifier = Modifier.align(Alignment.Center).padding(horizontal = 12.dp))
                    // For touch: smaller, bigger, done (dragging moves it).
                    Row(Modifier.align(Alignment.BottomCenter).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmallButton(Icons.Rounded.Remove, stringResource(R.string.video_floating_smaller)) { resize(-1) }
                        SmallButton(Icons.Rounded.Check, stringResource(R.string.video_floating_done), filled = true) { finishMove() }
                        SmallButton(Icons.Rounded.Add, stringResource(R.string.video_floating_bigger)) { resize(1) }
                    }
                }
            }
            AnimatedVisibility(big && !moving, enter = fadeIn() + scaleIn(initialScale = 0.9f), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))) {
                    SmallButton(Icons.Rounded.Close, stringResource(R.string.video_floating_close), Modifier.align(Alignment.TopEnd).padding(6.dp)) { session.close() }
                    SmallButton(Icons.Rounded.OpenInFull, stringResource(R.string.video_floating_expand), Modifier.align(Alignment.TopStart).padding(6.dp), onClick = onExpand)
                    SmallButton(Icons.Rounded.OpenWith, stringResource(R.string.video_floating_move), Modifier.align(Alignment.BottomStart).padding(6.dp)) { moving = true; docking = false }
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
/** The window's width, a share of the screen, small to large. */
private val SIZE_SHARES = floatArrayOf(0.22f, 0.3f, 0.4f)
/** Move mode ends by itself after this long without input. */
private const val MOVE_IDLE_MS = 8_000L
private val MIN_WIDTH = 240.dp
/** Below this the move hint would run into the move buttons: they say enough on their own. */
private val MOVE_HINT_MIN_H = 140.dp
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
    // A floating video goes into the card when one's on screen (a layout with a video card picked).
    LaunchedEffect(session.mode, item) { if (item != null && session.mode == VideoSession.Mode.FLOATING) session.mode = VideoSession.Mode.CARD }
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
