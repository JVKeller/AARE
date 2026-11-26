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

/**
 * The dashboard's quick layout switch: once a car has a saved layout, a button on the rail (or the
 * Dock's bar) opens a small picker, Automatic and each saved layout, and picking one shows it at
 * once, without the editor. The wheel's "Next layout" key (`CarKeyAction.NEXT_LAYOUT`) cycles them.
 */

/** This car's saved layouts, none before the editor has saved one. */
internal fun CarUiState.savedDashLayouts(): List<NamedDashLayout> =
    headUnitKey?.let { dashLayouts.forHeadUnit(it).layouts }.orEmpty()

/** The layout the dashboard shows now: a saved one's id, or null for Automatic. */
internal fun CarUiState.activeDashLayoutId(): String? =
    if (!dashboardCustom) null else headUnitKey?.let { dashLayouts.forHeadUnit(it).activeLayoutId }

/**
 * "Next layout" (a wheel key): the dashboard's next layout, cycling Automatic and the saved ones.
 * Nothing without a saved layout, or in the Classic look, whose home is the app grid.
 */
internal fun CarUiState.switchToNextDashLayout(actions: CarActions) {
    val key = headUnitKey ?: return
    if (layout == CarLayout.CLASSIC || savedDashLayouts().isEmpty()) return
    actions.switchDashLayout(dashLayouts.layoutAfter(key, activeDashLayoutId()))
}

/** Whether the layout button shows: on the dashboard, with a saved layout, not while editing one. */
internal fun CarUiState.showsLayoutButton(): Boolean =
    screen == CarScreen.Dashboard && !editingLayout && savedDashLayouts().isNotEmpty()

/** The picker over the dashboard while [CarUiState.layoutPickerOpen]; a tap outside or Back closes it. */
@Composable
internal fun BoxScope.DashLayoutPicker(state: CarUiState, actions: CarActions) {
    val open = state.layoutPickerOpen && state.showsLayoutButton()
    // Leaving the dashboard (or the last saved layout going) closes it for next time.
    LaunchedEffect(open) { if (!open) state.layoutPickerOpen = false }
    if (!open) return
    BackHandler { state.layoutPickerOpen = false }
    val active = state.activeDashLayoutId()
    val choices = listOf<Pair<String?, String>>(null to stringResource(R.string.dash_layout_automatic)) +
        state.savedDashLayouts().map { it.id to it.name }
    val focus = remember { FocusRequester() }
    // The knob starts on the layout shown now.
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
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
        choices.forEach { (id, name) ->
            val selected = id == active
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(MaterialTheme.shapes.medium)
                    .let { if (selected) it.focusRequester(focus) else it }
                    .carClickable(MaterialTheme.shapes.medium) {
                        state.layoutPickerOpen = false
                        if (!selected) actions.switchDashLayout(id)
                    }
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
