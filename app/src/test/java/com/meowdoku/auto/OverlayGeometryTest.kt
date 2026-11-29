package com.meowdoku.auto

import com.meowdoku.auto.overlay.OverlayGeometry
import com.meowdoku.auto.overlay.Position
import org.junit.Assert.assertEquals
import org.junit.Test

class OverlayGeometryTest {

    @Test
    fun keepsValidPosition() =
        assertEquals(Position(10, 20), OverlayGeometry.clamp(10, 20, 100, 100, 1080, 2000))

    @Test
    fun clampsAllEdges() {
        assertEquals(Position(0, 0), OverlayGeometry.clamp(-5, -5, 100, 100, 1080, 2000))
        assertEquals(Position(980, 1900), OverlayGeometry.clamp(5000, 5000, 100, 100, 1080, 2000))
    }

    @Test
    fun windowLargerThanScreenStaysAtOrigin() =
        assertEquals(Position(0, 0), OverlayGeometry.clamp(50, 50, 500, 500, 300, 300))
}
