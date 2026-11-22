package net.prototux.aare.ui.car

import kotlin.math.abs

/** Direction along which a [DashNode.Split] arranges its children. */
internal enum class SplitAxis {
    /** Children placed left to right; dividers between them are vertical bars. */
    HORIZONTAL,
    /** Children placed top to bottom; dividers between them are horizontal bars. */
    VERTICAL,
}

/** Visual orientation of a divider bar between two adjacent panes. */
internal enum class DividerOrientation {
    /** Tall vertical bar separating left and right panes (dragged along X). */
    VERTICAL,
    /** Wide horizontal bar separating top and bottom panes (dragged along Y). */
    HORIZONTAL,
}

/** How a saved layout handles cards that currently have nothing to show (e.g. no calendar event). */
internal enum class EmptyCardPolicy {
    /** Drop empty cards for rendering so neighbours take their space; never leaves the screen empty. */
    COLLAPSE,
    /** Keep every slot in place so the UI can draw an empty state (also used in edit mode). */
    KEEP,
}

/**
 * Pure-Kotlin split tree describing a dashboard arrangement. No gaps, no overlap.
 *
 * Every mutation returns a new canonical tree: weights within each [Split] are normalized to sum
 * to 1, single-child splits collapse, and nested splits sharing the same [SplitAxis] flatten.
 */
internal sealed interface DashNode {
    /**
     * One card slot. [id] stays stable across swaps and resizes so the UI can key composables
     * (keeping the hosted map surface alive) and stays separate from [cardId] so the same card
     * type may appear more than once in a layout. [cardId] is an open string id (`"map"`,
     * `"media"`, or future card types).
     */
    data class Leaf(
        val id: String,
        val cardId: String,
    ) : DashNode {
        init {
            require(id.isNotBlank()) { "Leaf id must not be blank" }
            require(cardId.isNotBlank()) { "Leaf cardId must not be blank" }
        }
    }

    /** Two or more children arranged along [axis], sized proportionally by [weights] (> 0). */
    data class Split(
        val axis: SplitAxis,
        val children: List<DashNode>,
        val weights: List<Float>,
    ) : DashNode {
        init {
            require(children.size >= 2) { "Split needs at least 2 children, got ${children.size}" }
            require(children.size == weights.size) {
                "children (${children.size}) and weights (${weights.size}) must match"
            }
            require(weights.all { it.isFinite() && it > 0f }) {
                "all split weights must be finite and > 0: $weights"
            }
        }
    }
}

/** Axis-aligned rectangle in container dp coordinates (origin at top-left). */
internal data class DashRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height
}

/**
 * Identifies the divider between child [index] and child `[index] + 1` of the [DashNode.Split]
 * reached by following child indices in [path] from the root (empty path = root split).
 */
internal data class DividerId(
    val path: List<Int>,
    val index: Int,
)

/** Computed position of a leaf card in dp. */
internal data class LeafLayout(
    val leaf: DashNode.Leaf,
    val rect: DashRect,
)

/** Computed position and orientation of a divider bar in dp. */
internal data class DividerLayout(
    val id: DividerId,
    val splitAxis: SplitAxis,
    val orientation: DividerOrientation,
    val rect: DashRect,
)

/** Complete laid-out geometry for a [DashNode] inside a container. */
internal data class DashGeometry(
    val leaves: List<LeafLayout>,
    val dividers: List<DividerLayout>,
) {
    fun rectOf(leafId: String): DashRect? = leaves.firstOrNull { it.leaf.id == leafId }?.rect
    fun divider(id: DividerId): DividerLayout? = dividers.firstOrNull { it.id == id }
}

/** Minimum usable size in dp for one card type. */
internal data class CardMinSize(
    val minWidth: Float,
    val minHeight: Float,
) {
    init {
        require(minWidth >= 0f && minHeight >= 0f) { "Minimum size must be >= 0" }
    }
}

/**
 * Minimum size table keyed by open string card id, with [fallback] for any unlisted or future
 * card id. Passed in by the UI when validating layouts or clamping divider drags.
 */
internal data class DashMinSizes(
    val byCardId: Map<String, CardMinSize> = emptyMap(),
    val fallback: CardMinSize = DEFAULT_CARD_MIN_SIZE,
) {
    fun of(cardId: String): CardMinSize = byCardId[cardId] ?: fallback
}

/**
 * Valid drag range for a divider in dp relative to its current position, plus valid snap targets
 * inside `[minDeltaDp, maxDeltaDp]`. Lets the UI clamp a live drag overlay without mutating the
 * tree (or rebuilding the map surface) until release.
 */
internal data class DividerBounds(
    val minDeltaDp: Float,
    val maxDeltaDp: Float,
    val snapDeltasDp: List<Float>,
) {
    /** Clamps a live drag offset to the safe range where no card drops below its minimum size. */
    fun clampDelta(deltaDp: Float): Float = deltaDp.coerceIn(minDeltaDp, maxDeltaDp)
}

/** Default gutter matching `LocalCarDimens.current.gutter` (`ui/theme/CarTheme.kt`). */
internal const val DEFAULT_GUTTER_DP = 12f

/** Magnetic snap radius as a fraction of the split's usable span (3% ≈ 30 dp on a 1000 dp split). */
internal const val DEFAULT_SNAP_THRESHOLD = 0.03f

/** Fallback minimum size for unknown or future card types. */
internal val DEFAULT_CARD_MIN_SIZE = CardMinSize(minWidth = 140f, minHeight = 100f)

/** Sensible defaults for v1 built-in card types; future/unknown card ids use [DEFAULT_CARD_MIN_SIZE]. */
internal val DEFAULT_MIN_SIZES = DashMinSizes(
    byCardId = mapOf(
        DashCard.MAP.id to CardMinSize(minWidth = 220f, minHeight = 180f),
        DashCard.MEDIA.id to CardMinSize(minWidth = 180f, minHeight = 100f),
        DashCard.CALENDAR.id to CardMinSize(minWidth = 180f, minHeight = 110f),
        DashCard.NOTIFICATION.id to CardMinSize(minWidth = 180f, minHeight = 110f),
        DashCard.WEATHER.id to CardMinSize(minWidth = 140f, minHeight = 100f),
    ),
    fallback = DEFAULT_CARD_MIN_SIZE,
)

private val SPLIT_SNAP_TARGETS = floatArrayOf(1f / 3f, 0.5f, 2f / 3f)
private const val MIN_WEIGHT_EPS = 1e-4f
private const val FIT_EPS = 0.05f

/** All leaves in left-to-right / top-to-bottom traversal order. */
internal fun DashNode.leaves(): List<DashNode.Leaf> = buildList {
    fun visit(node: DashNode) {
        when (node) {
            is DashNode.Leaf -> add(node)
            is DashNode.Split -> node.children.forEach(::visit)
        }
    }
    visit(this@leaves)
}

/** Finds a leaf by its stable [id], or null if not present. */
internal fun DashNode.findLeaf(id: String): DashNode.Leaf? = leaves().firstOrNull { it.id == id }

/**
 * Returns a canonical copy of [node]: weights in every split sum to 1, single-child splits are
 * collapsed, and nested splits along the same axis are flattened into their parent.
 */
internal fun normalizeTree(node: DashNode): DashNode = when (node) {
    is DashNode.Leaf -> node
    is DashNode.Split -> {
        val rawSum = node.weights.sum()
        val flatChildren = ArrayList<DashNode>(node.children.size)
        val flatWeights = ArrayList<Float>(node.weights.size)
        for (i in node.children.indices) {
            val child = normalizeTree(node.children[i])
            val share = node.weights[i] / rawSum
            if (child is DashNode.Split && child.axis == node.axis) {
                val childSum = child.weights.sum()
                for (j in child.children.indices) {
                    flatChildren.add(child.children[j])
                    flatWeights.add(share * (child.weights[j] / childSum))
                }
            } else {
                flatChildren.add(child)
                flatWeights.add(share)
            }
        }
        if (flatChildren.size == 1) {
            flatChildren[0]
        } else {
            val sum = flatWeights.sum()
            DashNode.Split(node.axis, flatChildren, flatWeights.map { it / sum })
        }
    }
}

// ---------------------------------------------------------------- geometry

/**
 * Computes the dp rectangle of every leaf and every divider inside `[0, widthDp] x [0, heightDp]`
 * with [gutterDp] between adjacent panes. Pure function: no gaps and no overlap.
 */
internal fun layoutGeometry(
    root: DashNode,
    widthDp: Float,
    heightDp: Float,
    gutterDp: Float = DEFAULT_GUTTER_DP,
): DashGeometry {
    val leaves = ArrayList<LeafLayout>()
    val dividers = ArrayList<DividerLayout>()
    val g = gutterDp.coerceAtLeast(0f)
    val bounds = DashRect(0f, 0f, widthDp.coerceAtLeast(0f), heightDp.coerceAtLeast(0f))

    fun layout(node: DashNode, rect: DashRect, path: List<Int>) {
        when (node) {
            is DashNode.Leaf -> leaves.add(LeafLayout(node, rect))
            is DashNode.Split -> {
                val n = node.children.size
                val horizontal = node.axis == SplitAxis.HORIZONTAL
                val totalSpan = if (horizontal) rect.width else rect.height
                val effGutter = if (n > 1) minOf(g, totalSpan / (n - 1)) else 0f
                val usable = (totalSpan - effGutter * (n - 1)).coerceAtLeast(0f)
                val weightSum = node.weights.sum()
                val start = if (horizontal) rect.left else rect.top
                val end = if (horizontal) rect.right else rect.bottom
                var cursor = start
                val divOrientation = if (horizontal) DividerOrientation.VERTICAL else DividerOrientation.HORIZONTAL

                for (i in 0 until n) {
                    val span = if (i < n - 1) {
                        usable * (node.weights[i] / weightSum)
                    } else {
                        (end - cursor).coerceAtLeast(0f)
                    }
                    val childRect = if (horizontal) {
                        DashRect(cursor, rect.top, span, rect.height)
                    } else {
                        DashRect(rect.left, cursor, rect.width, span)
                    }
                    layout(node.children[i], childRect, path + i)
                    cursor += span

                    if (i < n - 1) {
                        val divRect = if (horizontal) {
                            DashRect(cursor, rect.top, effGutter, rect.height)
                        } else {
                            DashRect(rect.left, cursor, rect.width, effGutter)
                        }
                        dividers.add(DividerLayout(DividerId(path, i), node.axis, divOrientation, divRect))
                        cursor += effGutter
                    }
                }
            }
        }
    }

    layout(root, bounds, emptyList())
    return DashGeometry(leaves, dividers)
}

// ---------------------------------------------------------------- minimum sizes & fit

/**
 * Exact minimum width or height that [node] needs along [axis] so that every descendant leaf stays
 * at or above its minimum size without changing any of [node]'s own internal weights.
 */
internal fun requiredSpan(
    node: DashNode,
    axis: SplitAxis,
    gutterDp: Float = DEFAULT_GUTTER_DP,
    minSizes: DashMinSizes = DEFAULT_MIN_SIZES,
): Float {
    val g = gutterDp.coerceAtLeast(0f)
    return when (node) {
        is DashNode.Leaf -> {
            val m = minSizes.of(node.cardId)
            if (axis == SplitAxis.HORIZONTAL) m.minWidth else m.minHeight
        }
        is DashNode.Split -> {
            if (node.axis != axis) {
                node.children.maxOf { requiredSpan(it, axis, g, minSizes) }
            } else {
                val sum = node.weights.sum()
                val gutters = g * (node.children.size - 1)
                var maxNeededUsable = 0f
                for (i in node.children.indices) {
                    val share = node.weights[i] / sum
                    val childReq = requiredSpan(node.children[i], axis, g, minSizes)
                    val neededUsable = if (share > 0f) childReq / share else Float.POSITIVE_INFINITY
                    if (neededUsable > maxNeededUsable) maxNeededUsable = neededUsable
                }
                gutters + maxNeededUsable
            }
        }
    }
}

/**
 * Whether every leaf in [root] meets its type's minimum width and height inside
 * `[widthDp] x [heightDp]`. Callers fall back to [defaultDashLayout] when this returns false.
 */
internal fun fits(
    root: DashNode,
    widthDp: Float,
    heightDp: Float,
    gutterDp: Float = DEFAULT_GUTTER_DP,
    minSizes: DashMinSizes = DEFAULT_MIN_SIZES,
): Boolean {
    if (widthDp <= 0f || heightDp <= 0f) return false
    val geom = layoutGeometry(root, widthDp, heightDp, gutterDp)
    return geom.leaves.all { (leaf, rect) ->
        val min = minSizes.of(leaf.cardId)
        rect.width + FIT_EPS >= min.minWidth && rect.height + FIT_EPS >= min.minHeight
    }
}

// ---------------------------------------------------------------- divider dragging & snapping

/**
 * Snaps a normalized position [raw] (0..1) to the nearest point in [targets] within [threshold],
 * or returns [raw] unchanged if no target is close enough.
 */
internal fun snapSplitFraction(
    raw: Float,
    targets: FloatArray = SPLIT_SNAP_TARGETS,
    threshold: Float = DEFAULT_SNAP_THRESHOLD,
): Float {
    if (threshold <= 0f || targets.isEmpty()) return raw
    val best = targets.minByOrNull { abs(it - raw) } ?: return raw
    return if (abs(best - raw) <= threshold) best else raw
}

private data class LocatedSplit(
    val split: DashNode.Split,
    val rect: DashRect,
)

private fun locateSplit(
    root: DashNode,
    path: List<Int>,
    widthDp: Float,
    heightDp: Float,
    gutterDp: Float,
): LocatedSplit? {
    val g = gutterDp.coerceAtLeast(0f)
    var node: DashNode = root
    var rect = DashRect(0f, 0f, widthDp.coerceAtLeast(0f), heightDp.coerceAtLeast(0f))
    for (childIndex in path) {
        val split = node as? DashNode.Split ?: return null
        if (childIndex !in split.children.indices) return null
        val n = split.children.size
        val horizontal = split.axis == SplitAxis.HORIZONTAL
        val totalSpan = if (horizontal) rect.width else rect.height
        val effGutter = if (n > 1) minOf(g, totalSpan / (n - 1)) else 0f
        val usable = (totalSpan - effGutter * (n - 1)).coerceAtLeast(0f)
        val weightSum = split.weights.sum()
        val start = if (horizontal) rect.left else rect.top
        val end = if (horizontal) rect.right else rect.bottom
        var cursor = start
        for (i in 0 until childIndex) {
            cursor += usable * (split.weights[i] / weightSum) + effGutter
        }
        val span = if (childIndex < n - 1) {
            usable * (split.weights[childIndex] / weightSum)
        } else {
            (end - cursor).coerceAtLeast(0f)
        }
        rect = if (horizontal) {
            DashRect(cursor, rect.top, span, rect.height)
        } else {
            DashRect(rect.left, cursor, rect.width, span)
        }
        node = split.children[childIndex]
    }
    val target = node as? DashNode.Split ?: return null
    return LocatedSplit(target, rect)
}

/**
 * Computes the safe drag range and valid snap points (as dp deltas from the divider's current
 * position) for [dividerId]. Returns null if [dividerId] does not match a divider in [root].
 */
internal fun dividerBounds(
    root: DashNode,
    dividerId: DividerId,
    widthDp: Float,
    heightDp: Float,
    gutterDp: Float = DEFAULT_GUTTER_DP,
    minSizes: DashMinSizes = DEFAULT_MIN_SIZES,
): DividerBounds? {
    val located = locateSplit(root, dividerId.path, widthDp, heightDp, gutterDp) ?: return null
    val split = located.split
    val i = dividerId.index
    if (i !in 0 until split.children.lastIndex) return null

    val g = gutterDp.coerceAtLeast(0f)
    val n = split.children.size
    val totalSpan = if (split.axis == SplitAxis.HORIZONTAL) located.rect.width else located.rect.height
    val effGutter = if (n > 1) minOf(g, totalSpan / (n - 1)) else 0f
    val usable = (totalSpan - effGutter * (n - 1)).coerceAtLeast(0f)
    if (usable <= 0f) return DividerBounds(0f, 0f, emptyList())

    val weightSum = split.weights.sum()
    val norm = FloatArray(n) { split.weights[it] / weightSum }
    val curShareI = norm[i]
    val pairShare = curShareI + norm[i + 1]
    val curSpanI = usable * curShareI
    val pairSpan = usable * pairShare

    val minI = requiredSpan(split.children[i], split.axis, g, minSizes)
    val minNext = requiredSpan(split.children[i + 1], split.axis, g, minSizes)
    val epsSpan = MIN_WEIGHT_EPS * usable

    // If the pair is already over-constrained on a shrunk screen, lock the divider in place.
    if (minI + minNext > pairSpan + FIT_EPS) {
        return DividerBounds(0f, 0f, emptyList())
    }
    val loSpanI = minI.coerceAtLeast(epsSpan).coerceAtMost(pairSpan - epsSpan)
    val hiSpanI = (pairSpan - minNext).coerceAtLeast(loSpanI).coerceAtMost(pairSpan - epsSpan)

    val cumBefore = (0 until i).fold(0f) { acc, k -> acc + norm[k] }
    val candidatePositions = buildList {
        // Whole-split landmarks (1/3, 1/2, 2/3)
        for (t in SPLIT_SNAP_TARGETS) add(t)
        // All n children equal
        add((i + 1).toFloat() / n.toFloat())
        // Adjacent pair equal (child[i] == child[i + 1])
        add(cumBefore + pairShare * 0.5f)
    }
    val snapDeltas = candidatePositions
        .map { pos -> (pos - cumBefore) * usable }
        .filter { spanI -> spanI >= loSpanI - FIT_EPS && spanI <= hiSpanI + FIT_EPS }
        .map { spanI -> spanI.coerceIn(loSpanI, hiSpanI) - curSpanI }
        .sorted()
        .fold(mutableListOf<Float>()) { acc, d ->
            if (acc.isEmpty() || abs(acc.last() - d) > 0.5f) acc.add(d)
            acc
        }

    return DividerBounds(
        minDeltaDp = loSpanI - curSpanI,
        maxDeltaDp = hiSpanI - curSpanI,
        snapDeltasDp = snapDeltas,
    )
}

/**
 * Moves [dividerId] by [deltaDp] along its split axis, clamped so no card drops below [minSizes].
 * When [snap] is true, snaps magnetically to 1/3, 1/2, 2/3, or equal within [snapThreshold]
 * (fraction of the split's usable span). Returns [root] unchanged if [dividerId] is invalid.
 */
internal fun moveDivider(
    root: DashNode,
    dividerId: DividerId,
    deltaDp: Float,
    widthDp: Float,
    heightDp: Float,
    gutterDp: Float = DEFAULT_GUTTER_DP,
    minSizes: DashMinSizes = DEFAULT_MIN_SIZES,
    snap: Boolean = true,
    snapThreshold: Float = DEFAULT_SNAP_THRESHOLD,
): DashNode {
    if (!deltaDp.isFinite()) return root
    val located = locateSplit(root, dividerId.path, widthDp, heightDp, gutterDp) ?: return root
    val bounds = dividerBounds(root, dividerId, widthDp, heightDp, gutterDp, minSizes) ?: return root
    val split = located.split
    val i = dividerId.index
    val g = gutterDp.coerceAtLeast(0f)
    val n = split.children.size
    val totalSpan = if (split.axis == SplitAxis.HORIZONTAL) located.rect.width else located.rect.height
    val effGutter = if (n > 1) minOf(g, totalSpan / (n - 1)) else 0f
    val usable = (totalSpan - effGutter * (n - 1)).coerceAtLeast(0f)
    if (usable <= 0f) return root

    val clampedDelta = bounds.clampDelta(deltaDp)
    val finalDelta = if (snap && snapThreshold > 0f && bounds.snapDeltasDp.isNotEmpty()) {
        val thresholdDp = usable * snapThreshold
        val nearest = bounds.snapDeltasDp.minByOrNull { abs(it - clampedDelta) }
        if (nearest != null && abs(nearest - clampedDelta) <= thresholdDp) nearest else clampedDelta
    } else {
        clampedDelta
    }

    val weightSum = split.weights.sum()
    val norm = split.weights.map { it / weightSum }.toMutableList()
    val pairShare = norm[i] + norm[i + 1]
    val newShareI = ((norm[i] * usable + finalDelta) / usable).coerceIn(MIN_WEIGHT_EPS, pairShare - MIN_WEIGHT_EPS)
    val newShareNext = (pairShare - newShareI).coerceAtLeast(MIN_WEIGHT_EPS)
    norm[i] = newShareI
    norm[i + 1] = newShareNext
    val newSum = norm.sum()
    val updatedSplit = split.copy(weights = norm.map { it / newSum })
    return replaceAtPath(root, dividerId.path, updatedSplit)
}

private fun replaceAtPath(node: DashNode, path: List<Int>, replacement: DashNode): DashNode {
    if (path.isEmpty()) return replacement
    val split = node as? DashNode.Split ?: return node
    val idx = path.first()
    if (idx !in split.children.indices) return node
    val nextChildren = split.children.toMutableList()
    nextChildren[idx] = replaceAtPath(split.children[idx], path.drop(1), replacement)
    return split.copy(children = nextChildren)
}

// ---------------------------------------------------------------- tree edits

/**
 * Swaps two leaves by their stable ids. Each [DashNode.Leaf] moves with its own [DashNode.Leaf.id]
 * so Compose `key(leaf.id)` keeps the map surface alive across swaps.
 */
internal fun swapLeaves(root: DashNode, idA: String, idB: String): DashNode {
    if (idA == idB) return root
    val leafA = root.findLeaf(idA) ?: return root
    val leafB = root.findLeaf(idB) ?: return root
    fun rewrite(node: DashNode): DashNode = when (node) {
        is DashNode.Leaf -> when (node.id) {
            idA -> leafB
            idB -> leafA
            else -> node
        }
        is DashNode.Split -> node.copy(children = node.children.map(::rewrite))
    }
    return rewrite(root)
}

/**
 * Splits [targetLeafId] to insert a new card of type [cardId]. If [axis] is null, splits along
 * the target leaf's longer dimension computed from [widthDp] x [heightDp] (horizontal if wide or
 * square, vertical if tall). If [after] is true the new card goes right/below; otherwise left/above.
 */
internal fun addCard(
    root: DashNode,
    targetLeafId: String,
    cardId: String,
    axis: SplitAxis? = null,
    after: Boolean = true,
    widthDp: Float = 0f,
    heightDp: Float = 0f,
    gutterDp: Float = DEFAULT_GUTTER_DP,
    newLeafId: String? = null,
): DashNode {
    if (cardId.isBlank()) return root
    val existing = root.leaves()
    if (existing.none { it.id == targetLeafId }) return root

    val resolvedAxis = axis ?: run {
        val rect = if (widthDp > 0f && heightDp > 0f) {
            layoutGeometry(root, widthDp, heightDp, gutterDp).rectOf(targetLeafId)
        } else {
            null
        }
        if (rect == null || rect.width >= rect.height) SplitAxis.HORIZONTAL else SplitAxis.VERTICAL
    }

    val usedIds = existing.mapTo(HashSet()) { it.id }
    val leafId = nextUniqueLeafId(cardId, usedIds, preferred = newLeafId)
    val newLeaf = DashNode.Leaf(id = leafId, cardId = cardId)

    fun insert(node: DashNode): DashNode = when (node) {
        is DashNode.Leaf -> if (node.id == targetLeafId) {
            val pair = if (after) listOf(node, newLeaf) else listOf(newLeaf, node)
            DashNode.Split(resolvedAxis, pair, listOf(0.5f, 0.5f))
        } else {
            node
        }
        is DashNode.Split -> node.copy(children = node.children.map(::insert))
    }
    return normalizeTree(insert(root))
}

/** Whether splitting [targetLeafId] to add [cardId] still fits every card's minimum size. */
internal fun canAddCard(
    root: DashNode,
    targetLeafId: String,
    cardId: String,
    widthDp: Float,
    heightDp: Float,
    gutterDp: Float = DEFAULT_GUTTER_DP,
    axis: SplitAxis? = null,
    minSizes: DashMinSizes = DEFAULT_MIN_SIZES,
): Boolean {
    val next = addCard(root, targetLeafId, cardId, axis = axis, widthDp = widthDp, heightDp = heightDp, gutterDp = gutterDp)
    return next != root && fits(next, widthDp, heightDp, gutterDp, minSizes)
}

/** Whether [leafId] can be removed without emptying the dashboard. */
internal fun canRemoveLeaf(root: DashNode, leafId: String): Boolean {
    val all = root.leaves()
    return all.size > 1 && all.any { it.id == leafId }
}

/**
 * Removes [leafId] from [root], collapsing any resulting single-child split so its sibling(s) take
 * the freed space. Never removes the last remaining card.
 */
internal fun removeLeaf(root: DashNode, leafId: String): DashNode {
    if (!canRemoveLeaf(root, leafId)) return root
    fun prune(node: DashNode): DashNode? = when (node) {
        is DashNode.Leaf -> if (node.id == leafId) null else node
        is DashNode.Split -> {
            val keptChildren = ArrayList<DashNode>(node.children.size)
            val keptWeights = ArrayList<Float>(node.weights.size)
            for (i in node.children.indices) {
                val kept = prune(node.children[i])
                if (kept != null) {
                    keptChildren.add(kept)
                    keptWeights.add(node.weights[i])
                }
            }
            when (keptChildren.size) {
                0 -> null
                1 -> keptChildren[0]
                else -> DashNode.Split(node.axis, keptChildren, keptWeights)
            }
        }
    }
    return normalizeTree(prune(root) ?: root)
}

/** Changes the card type displayed in [leafId], keeping its slot position and stable id. */
internal fun changeCard(root: DashNode, leafId: String, newCardId: String): DashNode {
    if (newCardId.isBlank()) return root
    if (root.findLeaf(leafId) == null) return root
    fun rewrite(node: DashNode): DashNode = when (node) {
        is DashNode.Leaf -> if (node.id == leafId) node.copy(cardId = newCardId) else node
        is DashNode.Split -> node.copy(children = node.children.map(::rewrite))
    }
    return rewrite(root)
}

internal fun nextUniqueLeafId(base: String, usedIds: Set<String>, preferred: String? = null): String {
    if (!preferred.isNullOrBlank() && preferred !in usedIds) return preferred
    val seed = base.trim().ifEmpty { "card" }
    if (seed !in usedIds) return seed
    var n = 2
    while ("$seed-$n" in usedIds) n++
    return "$seed-$n"
}

// ---------------------------------------------------------------- empty cards & default tree

/**
 * Prepares a saved [root] for live display given which card ids currently have content ([hasContent]).
 *
 * With [EmptyCardPolicy.COLLAPSE] (default), empty cards are dropped and their siblings take the
 * space — matching AARE's automatic dashboard — while keeping at least the first leaf if every card
 * is empty so the screen is never blank. Pass [EmptyCardPolicy.KEEP] in edit mode (or if the UI
 * prefers fixed slots with empty-state placeholders).
 */
internal fun resolveEmptyCards(
    root: DashNode,
    hasContent: (String) -> Boolean,
    policy: EmptyCardPolicy = EmptyCardPolicy.COLLAPSE,
): DashNode {
    if (policy == EmptyCardPolicy.KEEP) return root
    fun filter(node: DashNode): DashNode? = when (node) {
        is DashNode.Leaf -> if (hasContent(node.cardId)) node else null
        is DashNode.Split -> {
            val keptChildren = ArrayList<DashNode>(node.children.size)
            val keptWeights = ArrayList<Float>(node.weights.size)
            for (i in node.children.indices) {
                val kept = filter(node.children[i])
                if (kept != null) {
                    keptChildren.add(kept)
                    keptWeights.add(node.weights[i])
                }
            }
            when (keptChildren.size) {
                0 -> null
                1 -> keptChildren[0]
                else -> DashNode.Split(node.axis, keptChildren, keptWeights)
            }
        }
    }
    val filtered = filter(root)
    return if (filtered != null) normalizeTree(filtered) else root.leaves().first()
}

/**
 * Generates AARE's automatic dashboard tree for a container of [widthDp] x [heightDp] dp, matching
 * the four screen-shape rules in `Dashboard()` (`ui/car/CarShell.kt` lines 390–430) and the card
 * selection rules in `dashboardSlots()` (`ui/car/DashboardOrder.kt`).
 *
 * Used both for unknown head units / automatic mode and for "Reset to default".
 */
internal fun defaultDashLayout(
    widthDp: Float,
    heightDp: Float,
    gutterDp: Float = DEFAULT_GUTTER_DP,
    cardOrder: List<String> = DashCard.DEFAULT.map { it.id },
    isVisible: (String) -> Boolean = { true },
    fallbackCardId: String = DashCard.MAP.id,
): DashNode {
    val g = gutterDp.coerceAtLeast(0f)
    val portrait = heightDp > widthDp * 1.2f && heightDp >= 700f
    val narrow = !portrait && widthDp < 560f
    val veryWide = !portrait && !narrow && widthDp > heightDp * 2.1f
    val maxSlots = if (narrow) 2 else 3

    val cards = cardOrder
        .filter { it.isNotBlank() && isVisible(it) }
        .distinct()
        .take(maxSlots)
        .ifEmpty { listOf(fallbackCardId) }

    fun leaf(cardId: String) = DashNode.Leaf(id = cardId, cardId = cardId)
    if (cards.size == 1) return leaf(cards[0])

    return when {
        portrait -> {
            // CarShell.kt lines 391–402: weights 1.6, 1.0, and a 180 dp third card when present.
            val weights = if (cards.size == 2) {
                listOf(1.6f, 1f)
            } else {
                val usable = heightDp - 2f * g
                if (usable > 180f) {
                    val rest = usable - 180f
                    listOf(rest * (1.6f / 2.6f), rest * (1f / 2.6f), 180f)
                } else {
                    listOf(1.6f, 1f, 0.8f)
                }
            }
            normalizeTree(DashNode.Split(SplitAxis.VERTICAL, cards.map(::leaf), weights))
        }
        narrow -> {
            // CarShell.kt lines 403–410: one big card above a 112 dp strip.
            val usable = heightDp - g
            val weights = if (usable > 112f) listOf(usable - 112f, 112f) else listOf(1f, 0.5f)
            normalizeTree(DashNode.Split(SplitAxis.VERTICAL, cards.map(::leaf), weights))
        }
        veryWide -> {
            // CarShell.kt lines 411–418: up to three cards side by side (1.6 : 1.0 : 0.9).
            val weights = if (cards.size == 2) listOf(1.6f, 1f) else listOf(1.6f, 1f, 0.9f)
            normalizeTree(DashNode.Split(SplitAxis.HORIZONTAL, cards.map(::leaf), weights))
        }
        else -> {
            // CarShell.kt lines 419–430: big card (1.65) beside a column (1.0), stacked 1.3 : 1.0.
            val right: DashNode = if (cards.size == 2) {
                leaf(cards[1])
            } else {
                DashNode.Split(SplitAxis.VERTICAL, listOf(leaf(cards[1]), leaf(cards[2])), listOf(1.3f, 1f))
            }
            normalizeTree(DashNode.Split(SplitAxis.HORIZONTAL, listOf(leaf(cards[0]), right), listOf(1.65f, 1f)))
        }
    }
}
