package net.prototux.aare.ui.car

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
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
 * Home (the car's key, the rail's Home button): on the dashboard, the app list, as before; from the
 * app list or an app, the dashboard with its layout picker open, when the dashboard is on Custom,
 * asking is on ([CarUiState.dashboardAskOnHome]) and there's a layout to pick; otherwise just the
 * dashboard. Pressed again with the picker open, it closes it.
 */
internal fun CarUiState.homePressed(actions: CarActions) {
    when {
        layoutPickerOpen -> layoutPickerOpen = false
        screen == CarScreen.Dashboard -> actions.openLauncher()
        asksLayoutOnHome() -> openLayoutPicker(actions)
        else -> actions.goHome()
    }
}

/** Whether Home from an app asks which layout: Custom dashboard, asking on, something to pick. */
internal fun CarUiState.asksLayoutOnHome(): Boolean = dashboardCustom && dashboardAskOnHome && canPickDashLayout()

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
    // The dashboard's own area, as the car last drew it (the screen if not measured yet).
    val entry = state.headUnitKey?.let { state.dashLayouts.forHeadUnit(it) }
    val w = (entry?.contentWidthDp?.takeIf { it > 0 } ?: state.screenWidthDp).toFloat().coerceAtLeast(1f)
    val h = (entry?.contentHeightDp?.takeIf { it > 0 } ?: state.screenHeightDp).toFloat().coerceAtLeast(1f)
    val automatic = remember(w, h, state.dashboardCards, state.dashboardMapBig) {
        defaultDashLayout(w, h, cardOrder = state.dashboardCards.map { it.id }, mapBig = state.dashboardMapBig)
    }
    class Choice(val id: String?, val name: String, val root: DashNode, val starred: Boolean)
    val choices = listOf(Choice(null, stringResource(R.string.dash_layout_automatic), automatic, false)) +
        // The layout shown now stays on the list even when it isn't starred, so it's marked.
        (state.pickableDashLayouts() + state.savedDashLayouts().filter { it.id == active })
            .distinctBy { it.id }.map { Choice(it.id, it.name, it.root, it.favorite) }
    fun pick(id: String?) {
        state.layoutPickerOpen = false
        if (id != active) actions.switchDashLayout(id)
    }
    val list = rememberLazyListState()
    // The knob drives the picker itself, not the focus: the dashboard's cards behind it would take
    // the focus back (its starting point), so turns and tilts move a cursor here and a press picks.
    // It starts on the layout shown now, and stops at the first and the last (no going round).
    var cursor by remember { mutableIntStateOf(choices.indexOfFirst { it.id == active }.coerceAtLeast(0)) }
    DisposableEffect(choices.size) {
        val handler: (KeyEvent) -> Boolean? = { e ->
            val down = e.type == KeyEventType.KeyDown
            when (e.key) {
                Key.Tab -> { if (down) cursor = (cursor + if (e.isShiftPressed) -1 else 1).coerceIn(0, choices.size - 1); true }
                Key.DirectionDown, Key.DirectionRight -> { if (down) cursor = (cursor + 1).coerceIn(0, choices.size - 1); true }
                Key.DirectionUp, Key.DirectionLeft -> { if (down) cursor = (cursor - 1).coerceIn(0, choices.size - 1); true }
                Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { if (!down) pick(choices[cursor].id); true }
                else -> null
            }
        }
        CarKnobCapture.handler = handler
        onDispose { if (CarKnobCapture.handler === handler) CarKnobCapture.handler = null }
    }
    LaunchedEffect(cursor) { list.animateScrollToItem(cursor) }
    Box(
        Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.4f)).pointerInput(Unit) {
            awaitEachGesture { awaitFirstDown(); state.layoutPickerOpen = false }
        },
    )
    Column(
        Modifier.align(Alignment.Center).fillMaxWidth(0.94f).fillMaxHeight(0.82f)
            .clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(vertical = 12.dp),
    ) {
        Text(stringResource(R.string.dash_layout_switch), style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        // Most of the screen's height, so a layout's small cards can be made out; at most about 60 %
        // of the width, so the next one shows beside it and there's clearly more to scroll to.
        BoxWithConstraints(Modifier.weight(1f)) {
            val tall = (maxHeight - NAME_ROOM) * (w / h)
            val thumb = minOf(tall, maxWidth * 0.6f).coerceAtLeast(160.dp)
            LazyRow(state = list, contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(choices) { i, c ->
                    DashLayoutTile(c.name, c.root, w, h, current = c.id == active, knobOn = i == cursor && CarFocusVisibility.keyInput, starred = c.starred,
                        thumbWidth = thumb, modifier = Modifier.carClickable(RoundedCornerShape(16.dp), highlight = false) { pick(c.id) })
                }
            }
        }
    }
}

/** Room under a preview for its name, and the tile's padding. */
private val NAME_ROOM = 72.dp
