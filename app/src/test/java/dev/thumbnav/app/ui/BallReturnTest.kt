package dev.thumbnav.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BallReturnTest {
    @Test
    fun releaseBeginsAtTheCurrentPull() {
        assertEquals(.6f, ballReturnPull(.6f, 0f), .0001f)
        assertTrue(ballReturnPull(.6f, 40f) in 0f..0.3f)
    }

    @Test
    fun lobeRetractsInAbout65MillisThenCompresses() {
        assertTrue(ballReturnPull(1f, 64f) > 0f)
        assertTrue(ballReturnPull(1f, 66f) < 0f)
        assertTrue(ballReturnPull(1f, 100f) in -.25f..-.15f)
    }

    @Test
    fun returnSettlesExactlyAtRest() {
        assertTrue(kotlin.math.abs(ballReturnPull(1f, 280f)) < .01f)
        assertEquals(0f, ballReturnPull(1f, BallReturnMillis), .0001f)
        assertEquals(0f, ballReturnPull(0f, 100f), .0001f)
    }
}
