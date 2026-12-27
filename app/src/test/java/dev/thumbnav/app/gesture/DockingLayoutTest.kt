package dev.thumbnav.app.gesture

import org.junit.Assert.assertEquals
import org.junit.Test

class DockingLayoutTest {
    @Test
    fun effectiveMarginsUseAxisPercentagesOrTouchRadiusPlusGap() {
        val layout = DockingLayout(
            widthDp = 800f, heightDp = 500f, touchDiameterDp = 60f,
            left = 0.1f, right = 0f, top = 0.02f, bottom = 0.1f, snap = false,
        )
        assertEquals(DockingBounds(80f, 768f, 32f, 450f), layout.bounds)
        assertEquals(DpOffset(80f, 450f), layout.restore(0f, 1f))
        assertEquals(DpOffset(768f, 32f), layout.restore(1f, 0f))
    }

    @Test
    fun touchSizeAndExtraClearanceAreIndependentOfVisualBallSize() {
        val layout = DockingLayout(
            widthDp = 500f, heightDp = 800f, touchDiameterDp = 80f,
            left = 0f, right = 0f, top = 0f, bottom = 0f, snap = false,
            extraClearanceDp = 3f,
        )
        assertEquals(DockingBounds(43f, 457f, 43f, 757f), layout.bounds)
    }

    @Test
    fun oversizedMarginIsCappedAt35PercentAndSmallViewportUsesCenter() {
        val layout = DockingLayout(50f, 200f, 60f, 0.1f, 0.1f, 1f, 0f, true)
        assertEquals(DockingBounds(25f, 25f, 70f, 168f), layout.bounds)
        assertEquals(DpOffset(25f, 70f), layout.restore(0.9f, 0.1f))
        assertEquals(DpOffset(25f, 168f), layout.drag(DpOffset(25f, 70f), DpOffset(20f, 200f)))
    }

    @Test
    fun asymmetricSnapUsesClosestVirtualSideAndExactTieUsesRight() {
        val layout = DockingLayout(800f, 500f, 60f, 0.25f, 0.05f, 0.1f, 0.2f, true)
        val top = layout.settle(DpOffset(479.99f, 0f))
        assertEquals(DpOffset(200f, 50f), top.centerDp)
        assertEquals(0.25f, top.xFraction, 0.0001f)
        assertEquals(0.1f, top.yFraction, 0.0001f)
        assertEquals(DpOffset(760f, 400f), layout.settle(DpOffset(480f, 500f)).centerDp)
        assertEquals(DpOffset(200f, 250f), layout.restore(0.55f, 0.5f))
    }

    @Test
    fun draggingClampsContinuouslyAndSnapsOnlyOnRelease() {
        val layout = DockingLayout(800f, 500f, 60f, 0.1f, 0.1f, 0.2f, 0.08f, true)
        val anchor = layout.restore(0.9f, 0.62f)
        val centerDuringDrag = layout.drag(anchor, DpOffset(-460f, -300f))
        assertEquals(DpOffset(260f, 100f), centerDuringDrag)
        assertEquals(DpOffset(80f, 100f), layout.settle(centerDuringDrag).centerDp)
    }

    @Test
    fun freePlacementPersistsClampedPositionAndRestoresIt() {
        val layout = DockingLayout(800f, 500f, 60f, 0.1f, 0.1f, 0.08f, 0.08f, false)
        val anchor = layout.restore(0.9f, 0.62f)
        val dragged = layout.drag(anchor, DpOffset(-300f, 240f))
        val saved = layout.settle(dragged)
        assertEquals(DpOffset(420f, 460f), saved.centerDp)
        assertEquals(0.525f, saved.xFraction, 0.0001f)
        assertEquals(0.92f, saved.yFraction, 0.0001f)
        val restored = layout.restore(saved.xFraction, saved.yFraction)
        assertEquals(saved.centerDp.x, restored.x, 0.0001f)
        assertEquals(saved.centerDp.y, restored.y, 0.0001f)
    }

    @Test
    fun landscapeAndPortraitRestoreFromIndependentSettings() {
        val landscape = DockingLayout(800f, 500f, 60f, 0.1f, 0.1f, 0.08f, 0.08f, true)
        val portrait = DockingLayout(500f, 800f, 60f, 0.1f, 0.1f, 0.06f, 0.06f, false)
        val landscapeCenter = landscape.restore(0.9f, 0.62f)
        val portraitCenter = portrait.restore(0.9f, 0.74f)
        assertEquals(DpOffset(720f, 310f), landscapeCenter)
        assertEquals(DpOffset(450f, 592f), portraitCenter)
        assertEquals(DpOffset(350f, 632f), portrait.drag(portraitCenter, DpOffset(-100f, 40f)))
        assertEquals(landscapeCenter, landscape.restore(0.9f, 0.62f))
    }
}
