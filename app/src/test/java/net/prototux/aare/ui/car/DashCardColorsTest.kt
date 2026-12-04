package net.prototux.aare.ui.car

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DashCardColorsTest {
    private val car = HeadUnitKey("Mazda Connect", 1700, 640)
    private val tree = DashNode.Split(SplitAxis.HORIZONTAL, listOf(
        DashNode.Leaf("viz", DashCard.VISUALIZER.id),
        DashNode.Leaf("clock", DashCard.CLOCK.id),
    ), listOf(1f, 1f))

    @Test
    fun coloursAndArtAreSavedPerLayoutAndPerCard() {
        val red = withOpacity(0xFFB71C1C.toInt(), 60)
        val root = setLeafShowArt(setLeafColor(tree, "clock", red), "viz", true)
        val store = DashLayoutStore()
            .saveLayout(car, NamedDashLayout("a", "A", root), activate = true)
            .setLayoutCardColor(car, "a", 0xFF000000.toInt())
        val back = DashLayoutStore.fromJson(store.toJson())
        assertEquals(store, back)
        val layout = back.forHeadUnit(car).layouts.single()
        assertEquals(0xFF000000.toInt(), layout.cardColorArgb)
        assertEquals(red, layout.root.findLeaf("clock")!!.colorArgb)
        assertTrue(layout.root.findLeaf("viz")!!.showArt)
        assertFalse(layout.root.findLeaf("clock")!!.showArt)
        // Unset again; unchanged returns the same tree.
        assertNull(setLeafColor(root, "clock", null).findLeaf("clock")!!.colorArgb)
        assertSame(root, setLeafColor(root, "clock", red))
        assertSame(root, setLeafShowArt(root, "viz", true))
    }

    @Test
    fun aCardsOwnColourWinsOverItsLayouts() {
        assertEquals(1, resolveCardColor(1, 2))
        assertEquals(2, resolveCardColor(null, 2))
        assertNull(resolveCardColor(null, null))
        assertFalse(cardTakesColor(DashCard.MAP.id))
        assertTrue(cardTakesColor(DashCard.CLOCK.id))
        assertTrue(cardTakesArt(DashCard.VISUALIZER.id))
        assertFalse(cardTakesArt(DashCard.CLOCK.id))
    }

    @Test
    fun opacityLivesInTheAlpha() {
        val c = withOpacity(0xFF123456.toInt(), 50)
        assertEquals(0x123456, c and 0xFFFFFF)
        assertEquals(50, opacityOf(c))
        assertEquals(100, opacityOf(0xFF000000.toInt()))
        assertEquals(0, opacityOf(withOpacity(c, -5)))
    }

    @Test
    fun savedColoursReadBack() {
        assertEquals(0x80FF0000.toInt(), decodeColor("#80FF0000"))
        assertEquals(0xFF00FF00.toInt(), decodeColor("#00FF00"))
        assertEquals("#80FF0000", encodeColor(0x80FF0000.toInt()))
        assertNull(decodeColor("red"))
        assertNull(decodeColor(12))
        assertNull(decodeColor(null))
    }

    @Test
    fun textReadsOnTheBackground() {
        assertEquals(Color(0xFF1B1B1F), readableOn(Color.White))
        assertEquals(Color(0xFFF1F0F4), readableOn(Color.Black))
        assertNull(readableOn(Color.White.copy(alpha = 0.3f)))
    }
}
