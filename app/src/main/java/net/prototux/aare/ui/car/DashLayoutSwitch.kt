package net.prototux.aare.ui.car

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.isShiftPressed

/**
 * The dashboard's quick layout switch: once a car has a saved layout, Home pressed on the dashboard
 * (the car's key, or a long press on the rail's Apps/Home button or the Dock's) opens a small
 * picker, Automatic and the layouts starred in the editor (all of them while none is), and picking
 * one shows it at once, without the editor. Home from an app still goes straight to the dashboard.
 * The wheel's "Next layout" key (`CarKeyAction.NEXT_LAYOUT`) cycles the same choices.
 */

/** This car's saved layouts, none before the editor has saved one. */
internal fun CarUiState.savedDashLayouts(): List<NamedDashLayout> =
    headUnitKey?.let { dashLayouts.forHeadUnit(it).layouts }.orEmpty()

/** The saved layouts the picker offers: the starred ones, or all of them while none is starred. */
internal fun CarUiState.pickableDashLayouts(): List<NamedDashLayout> {
    val saved = savedDashLayouts()
    return saved.filter { it.favorite }.ifEmpty { saved }
}

/** The layout the dashboard shows now: a saved one's id, or null for Automatic. */
internal fun CarUiState.activeDashLayoutId(): String? =
    if (!dashboardCustom) null else headUnitKey?.let { dashLayouts.forHeadUnit(it).activeLayoutId }

/**
 * "Next layout" (a wheel key): the dashboard's next layout, cycling Automatic and the saved ones.
 * Nothing without a saved layout, or in the Classic look, whose home is the app grid.
 */
internal fun CarUiState.switchToNextDashLayout(actions: CarActions) {
    if (headUnitKey == null || layout == CarLayout.CLASSIC) return
    val choices = listOf<String?>(null) + pickableDashLayouts().map { it.id }
    if (choices.size < 2) return
    val i = choices.indexOf(activeDashLayoutId()).coerceAtLeast(0)
    actions.switchDashLayout(choices[(i + 1) % choices.size])
}

/** Whether there's a layout to pick: a saved one, and a dashboard (not Classic's app grid, not while editing). */
internal fun CarUiState.canPickDashLayout(): Boolean =
    layout != CarLayout.CLASSIC && !editingLayout && savedDashLayouts().isNotEmpty()

/**
 * Home: from elsewhere, the dashboard; on the dashboard, the layout picker (opened or closed) when
 * there's a layout to pick.
 */
internal fun CarUiState.homePressed(actions: CarActions) {
    if (screen == CarScreen.Dashboard && canPickDashLayout()) layoutPickerOpen = !layoutPickerOpen
    else actions.goHome()
}

/** A long press on the Apps/Home button: the dashboard with its layout picker open. */
internal fun CarUiState.openLayoutPicker(actions: CarActions) {
    if (!canPickDashLayout()) return
    if (screen != CarScreen.Dashboard) actions.goHome()
    layoutPickerOpen = true
}

/** The picker over the dashboard while [CarUiState.layoutPickerOpen]; a tap outside or Back closes it. */
@Composable
internal fun BoxScope.DashLayoutPicker(state: CarUiState, actions: CarActions) {
    val open = state.layoutPickerOpen && state.screen == CarScreen.Dashboard && state.canPickDashLayout()
    // Leaving the dashboard (or the last saved layout going) closes it for next time.
    LaunchedEffect(open) { if (!open) state.layoutPickerOpen = false }
    if (!open) return
    BackHandler { state.layoutPickerOpen = false }
    val active = state.activeDashLayoutId()
    val choices = listOf<Pair<String?, String>>(null to stringResource(R.string.dash_layout_automatic)) +
        // The layout shown now stays on the list even when it isn't starred, so it's marked.
        (state.pickableDashLayouts() + state.savedDashLayouts().filter { it.id == active })
            .distinctBy { it.id }.map { it.id to it.name }
    fun pick(id: String?) {
        state.layoutPickerOpen = false
        if (id != active) actions.switchDashLayout(id)
    }
    // The knob drives the picker itself, not the focus: the dashboard's cards behind it would take
    // the focus back (its starting point), so turns and tilts move a cursor here and a press picks.
    // It starts on the layout shown now.
    var cursor by remember { mutableIntStateOf(choices.indexOfFirst { it.first == active }.coerceAtLeast(0)) }
    DisposableEffect(choices.size) {
        val handler: (KeyEvent) -> Boolean? = { e ->
            val down = e.type == KeyEventType.KeyDown
            when (e.key) {
                Key.Tab -> { if (down) cursor = (cursor + if (e.isShiftPressed) -1 else 1).mod(choices.size); true }
                Key.DirectionDown, Key.DirectionRight -> { if (down) cursor = (cursor + 1).mod(choices.size); true }
                Key.DirectionUp, Key.DirectionLeft -> { if (down) cursor = (cursor - 1).mod(choices.size); true }
                Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { if (!down) pick(choices[cursor].first); true }
                else -> null
            }
        }
        CarKnobCapture.handler = handler
        onDispose { if (CarKnobCapture.handler === handler) CarKnobCapture.handler = null }
    }
    Box(
        Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.4f)).pointerInput(Unit) {
            awaitEachGesture { awaitFirstDown(); state.layoutPickerOpen = false }
        },
    )
    Column(
        Modifier.align(Alignment.Center).widthIn(min = 260.dp, max = 420.dp).heightIn(max = 480.dp)
            .clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(vertical = 12.dp).verticalScroll(rememberScrollState()),
    ) {
        Text(stringResource(R.string.dash_layout_switch), style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        choices.forEachIndexed { i, (id, name) ->
            val selected = id == active
            val knobOn = i == cursor && CarFocusVisibility.keyInput
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(MaterialTheme.shapes.medium)
                    .background(if (knobOn) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                    .carClickable(MaterialTheme.shapes.medium, highlight = false) { pick(id) }
                    .padding(horizontal = 12.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Start,
            ) {
                Box(Modifier.size(24.dp)) {
                    if (selected) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.width(12.dp))
                Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}
