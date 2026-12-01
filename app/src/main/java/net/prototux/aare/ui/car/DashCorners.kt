package net.prototux.aare.ui.car

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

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

/**
 * How far a card's content keeps from its edges so the corners don't cut into it: a corner of
 * radius r runs r × (1 − 1/√2) ≈ 0.29 r in from each edge at 45°, and 0.4 r leaves the text some
 * room beyond the curve. [DASH_CORNER_ROUND] is half the card's shorter side ([widthDp] ×
 * [heightDp]); a radius can't be more than that anyway. Zero for the theme's corners (null), so
 * those cards keep exactly the padding they had.
 */
internal fun cardInset(cornerDp: Int?, widthDp: Float, heightDp: Float): Dp {
    if (cornerDp == null) return 0.dp
    val half = minOf(widthDp, heightDp).coerceAtLeast(0f) / 2
    val radius = if (cornerDp >= DASH_CORNER_ROUND) half else minOf(cornerDp.toFloat(), half)
    return ceil(radius * CORNER_INSET).dp
}

private const val CORNER_INSET = 0.4f

/** How far a card's content keeps from its sides ([horizontal]) and from its top and bottom ([vertical]). */
internal data class CardInsets(val horizontal: Dp, val vertical: Dp)

/**
 * [cardInset] per axis, so a pill doesn't lose room it doesn't need to: the content's corner only
 * has to stay inside the curve, (1 − a)² + (1 − b)² < 1 for insets a and b in radii, and 0.22 by
 * 0.4 does that as well as 0.4 by 0.4. The small one goes where the room is wanted: along a long
 * card (a turn card: its arrow and text spread sideways), across a squarer one (a clock, the
 * weather: their text grows with the shorter side).
 */
internal fun cardInsets(cornerDp: Int?, widthDp: Float, heightDp: Float): CardInsets {
    if (cornerDp == null) return CardInsets(0.dp, 0.dp)
    val w = widthDp.coerceAtLeast(0f)
    val h = heightDp.coerceAtLeast(0f)
    val half = minOf(w, h) / 2
    val radius = if (cornerDp >= DASH_CORNER_ROUND) half else minOf(cornerDp.toFloat(), half)
    val long = maxOf(w, h) >= minOf(w, h) * LONG_CARD
    val along = if (long) CORNER_INSET_SMALL else CORNER_INSET
    val across = if (long) CORNER_INSET else CORNER_INSET_SMALL
    val wide = w >= h
    return CardInsets(ceil(radius * if (wide) along else across).dp, ceil(radius * if (wide) across else along).dp)
}

private const val CORNER_INSET_SMALL = 0.22f
/** A card this many times longer than it is wide counts as long ([cardInsets]). */
private const val LONG_CARD = 1.8f

/** A dashboard card's [cardInsets], set by the dashboard with [LocalCardShape]; zero elsewhere. */
internal val LocalCardInset = staticCompositionLocalOf { CardInsets(0.dp, 0.dp) }

/** A card's own padding, grown to its [LocalCardInset] where that's more: the same on every side once the corners need it. */
@Composable
internal fun cardPadding(horizontal: Dp, vertical: Dp = horizontal): PaddingValues = cardPadding(horizontal, vertical, horizontal, vertical)

@Composable
internal fun cardPadding(start: Dp, top: Dp, end: Dp, bottom: Dp): PaddingValues {
    val inset = LocalCardInset.current
    return PaddingValues(maxOf(start, inset.horizontal), maxOf(top, inset.vertical), maxOf(end, inset.horizontal), maxOf(bottom, inset.vertical))
}

/** One side's padding, grown to the card's [LocalCardInset] (for padding a card works out itself). */
@Composable
internal fun cardPad(padding: Dp): Dp = maxOf(padding, LocalCardInset.current.horizontal, LocalCardInset.current.vertical)
