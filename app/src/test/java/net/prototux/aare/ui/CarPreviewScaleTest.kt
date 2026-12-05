package net.prototux.aare.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class CarPreviewScaleTest {
    @Test fun aWideCarFitsThePhonesWidth() = assertEquals(0.75f, previewScale(900f, 400f, 1200, 400), 1e-4f)

    @Test fun aTallerCarFitsThePhonesHeight() = assertEquals(0.5f, previewScale(900f, 400f, 1200, 800), 1e-4f)

    @Test fun nothingToFitLeavesItAlone() {
        assertEquals(1f, previewScale(900f, 400f, 0, 400), 0f)
        assertEquals(1f, previewScale(0f, 400f, 1200, 400), 0f)
    }
}
