package net.prototux.aare.ui.car

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The shape of a card whose corners are [cornerDp] ([resolveCardCorner]): null is the theme's
 * [themeRadius], exactly the shape cards had before corners could be set; [DASH_CORNER_ROUND] is
 * half the shorter side (a circle, a pill).
 */
internal fun cardShape(cornerDp: Int?, themeRadius: Dp): Shape = when {
    cornerDp == null -> RoundedCornerShape(themeRadius)
    cornerDp >= DASH_CORNER_ROUND -> RoundedCornerShape(50)
    else -> RoundedCornerShape(cornerDp.dp)
}

/** A dashboard card's shape, set by the dashboard for [Card]; null elsewhere (the theme's corners). */
internal val LocalCardShape = staticCompositionLocalOf<Shape?> { null }
