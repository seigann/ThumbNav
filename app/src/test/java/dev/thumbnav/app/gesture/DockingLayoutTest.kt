package dev.thumbnav.app.gesture

import dev.thumbnav.app.gesture.DockingLayout.StashEdge
import org.junit.Assert.assertEquals
import org.junit.Test

class DockingLayoutTest {
    @Test
    fun effectiveMarginsUseAxisPercentagesOrTouchRadiusPlusGap() {
        val layout = DockingLayout(
            widthDp = 800f, heightDp = 500f, touchDiameterDp = 60f,
            left = 0.1f, right = 0f, top = 0.02f, bottom = 0.1f,
        )
        assertEquals(DockingBounds(80f, 768f, 32f, 450f), layout.bounds)
        assertEquals(DpOffset(80f, 450f), layout.restore(0f, 1f))
        assertEquals(DpOffset(768f, 32f), layout.restore(1f, 0f))
    }

    @Test
    fun touchSizeAndExtraClearanceAreIndependentOfVisualBallSize() {
        val layout = DockingLayout(
            widthDp = 500f, heightDp = 800f, touchDiameterDp = 80f,
            left = 0f, right = 0f, top = 0f, bottom = 0f,
            extraClearanceDp = 3f,
        )
        assertEquals(DockingBounds(43f, 457f, 43f, 757f), layout.bounds)
    }

    @Test
    fun oversizedMarginIsCappedAt35PercentAndSmallViewportUsesCenter() {
        val layout = DockingLayout(50f, 200f, 60f, 0.1f, 0.1f, 1f, 0f)
        assertEquals(DockingBounds(25f, 25f, 70f, 168f), layout.bounds)
        assertEquals(DpOffset(25f, 70f), layout.restore(0.9f, 0.1f))
        assertEquals(DpOffset(25f, 168f), layout.drag(DpOffset(25f, 70f), DpOffset(20f, 200f)))
    }

    @Test
    fun virtualStashUsesClosestVirtualSideAndExactTieUsesRight() {
        val layout = DockingLayout(800f, 500f, 60f, 0.25f, 0.05f, 0.1f, 0.2f)
        val nearLeft = layout.stash(DpOffset(479.99f, 0f), false, StashEdge.VIRTUAL, 46f)
        assertEquals(DpOffset(479.99f, 50f), nearLeft.operationCenterDp)
        assertEquals(DpOffset(200f, 50f), nearLeft.idleCenterDp)
        val tie = layout.stash(DpOffset(480f, 500f), false, StashEdge.VIRTUAL, 46f)
        assertEquals(DpOffset(480f, 400f), tie.operationCenterDp)
        assertEquals(DpOffset(760f, 400f), tie.idleCenterDp)
    }

    @Test
    fun physicalStashUsesPhysicalMidpointAndPresetVisualExposure() {
        val layout = DockingLayout(
            800f, 500f, 80f, 0.25f, 0.05f, 0.1f, 0.2f,
            screenBoundsDp = DockingBounds(-40f, 820f, 0f, 500f),
        )
        val anchor = DpOffset(410f, 200f)
        val physical = layout.stash(anchor, false, StashEdge.PHYSICAL, 46f)
        val virtual = layout.stash(anchor, false, StashEdge.VIRTUAL, 46f)
        assertEquals(811.72f, physical.idleCenterDp.x, 0.0001f)
        assertEquals(anchor.y, physical.idleCenterDp.y, 0f)
        assertEquals(anchor, physical.operationCenterDp)
        assertEquals(DpOffset(175f, 200f), virtual.idleCenterDp)

        val physicalLeft = layout.stash(DpOffset(350f, 200f), false, StashEdge.PHYSICAL, 50f)
        assertEquals(DpOffset(-31f, 200f), physicalLeft.idleCenterDp)
        val atMidpoint = layout.stash(DpOffset(390f, 200f), false, StashEdge.PHYSICAL, 50f)
        assertEquals(DpOffset(811f, 200f), atMidpoint.idleCenterDp)
    }

    @Test
    fun marginsUseFullScreenDimensionsEvenWhenTheSafeViewportIsInset() {
        val layout = DockingLayout(
            450f, 500f, 60f, 0.35f, 0f, 0.1f, 0.2f,
            screenBoundsDp = DockingBounds(0f, 800f, -20f, 530f),
        )
        assertEquals(DockingBounds(280f, 418f, 35f, 420f), layout.bounds)
        assertEquals(DpOffset(280f, 420f), layout.restore(0f, 1f))
    }

    @Test
    fun pinningLeavesTheOperationCenterAndRestoredStashPreferenceIntact() {
        val layout = DockingLayout(800f, 500f, 60f, 0.1f, 0.1f, 0.08f, 0.08f)
        val saved = layout.settle(DpOffset(510f, 231f))
        val auto = layout.stash(saved.centerDp, false, StashEdge.VIRTUAL, 46f)
        val pinned = layout.stash(auto.operationCenterDp, true, StashEdge.VIRTUAL, 46f)
        assertEquals(saved.centerDp, pinned.idleCenterDp)
        assertEquals(saved, layout.settle(pinned.operationCenterDp))
        assertEquals(auto, layout.stash(pinned.operationCenterDp, false, StashEdge.VIRTUAL, 46f))
    }

    @Test
    fun sameSideAndCrossSideDropsSettleExactlyWhereDragArtworkEnded() {
        val layout = DockingLayout(800f, 500f, 60f, 0.1f, 0.1f, 0.2f, 0.08f)
        val anchor = layout.restore(0.9f, 0.62f)
        val sameSide = layout.drag(anchor, DpOffset(0f, -300f))
        assertEquals(DpOffset(720f, 100f), sameSide)
        assertEquals(sameSide, layout.settle(sameSide).centerDp)

        val crossSide = layout.drag(anchor, DpOffset(-460f, -300f))
        assertEquals(DpOffset(260f, 100f), crossSide)
        assertEquals(crossSide, layout.settle(crossSide).centerDp)
    }

    @Test
    fun freePlacementPersistsClampedPositionAndRestoresIt() {
        val layout = DockingLayout(800f, 500f, 60f, 0.1f, 0.1f, 0.08f, 0.08f)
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
        val landscape = DockingLayout(800f, 500f, 60f, 0.1f, 0.1f, 0.08f, 0.08f)
        val portrait = DockingLayout(500f, 800f, 60f, 0.1f, 0.1f, 0.06f, 0.06f)
        val landscapeCenter = landscape.restore(0.9f, 0.62f)
        val portraitCenter = portrait.restore(0.9f, 0.74f)
        assertEquals(DpOffset(720f, 310f), landscapeCenter)
        assertEquals(DpOffset(450f, 592f), portraitCenter)
        assertEquals(DpOffset(350f, 632f), portrait.drag(portraitCenter, DpOffset(-100f, 40f)))
        assertEquals(landscapeCenter, landscape.stash(landscapeCenter, true, StashEdge.VIRTUAL, 46f).idleCenterDp)
        val portraitIdle = portrait.stash(portraitCenter, false, StashEdge.PHYSICAL, 50f)
        assertEquals(DpOffset(491f, 592f), portraitIdle.idleCenterDp)
        assertEquals(landscapeCenter, landscape.restore(0.9f, 0.62f))
    }

    @Test
    fun touchOnPhysicalStashRestoresAnchorAndUsesTheSameTouchForSwipeOrDrag() {
        val layout = DockingLayout(500f, 800f, 60f, 0.1f, 0.1f, 0.06f, 0.06f)
        val anchor = layout.restore(0.8f, 0.74f)
        val stashed = layout.stash(anchor, false, StashEdge.PHYSICAL, 46f)
        val tracker = GestureTracker()
        tracker.down(0, setOf(Direction.LEFT), true)
        assertEquals(GestureEvent.Swipe(Direction.LEFT), tracker.up(100, -40f, 0f).event)

        tracker.down(200, setOf(Direction.LEFT), true)
        tracker.tick(700)
        val event = tracker.up(730, -40f, 10f).event as GestureEvent.Place
        val dropped = layout.settle(layout.drag(stashed.operationCenterDp, event.offsetDp))
        assertEquals(DpOffset(360f, anchor.y + 10f), dropped.centerDp)
        assertEquals(anchor, layout.restore(0.8f, 0.74f))
    }

    @Test
    fun tinyViewportKeepsVirtualGeometryAndPhysicalExposureWithinEdges() {
        val layout = DockingLayout(10f, 10f, 60f, 0.35f, 0.35f, 0.35f, 0.35f)
        val anchor = DpOffset(5f, 5f)
        assertEquals(StashPosition(anchor, anchor), layout.stash(anchor, false, StashEdge.VIRTUAL, 52f))
        assertEquals(StashPosition(anchor, anchor), layout.stash(anchor, false, StashEdge.PHYSICAL, 52f))
    }
}
