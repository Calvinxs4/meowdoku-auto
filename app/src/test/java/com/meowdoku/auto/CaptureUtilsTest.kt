package com.meowdoku.auto

import com.meowdoku.auto.capture.CaptureSize
import com.meowdoku.auto.capture.FrameStore
import com.meowdoku.auto.capture.FrameThrottle
import com.meowdoku.auto.capture.PixelRows
import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CaptureUtilsTest {

    @Test
    fun smallScreenKeepsSize() =
        assertEquals(CaptureSize(720, 1280, 320), CaptureSize.fit(720, 1280, 320))

    @Test
    fun largeScreenIsScaledInBothOrientations() {
        assertEquals(CaptureSize(720, 1600, 236), CaptureSize.fit(1220, 2712, 400))
        assertEquals(CaptureSize(1600, 720, 236), CaptureSize.fit(2712, 1220, 400))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsEmptyScreen() {
        CaptureSize.fit(0, 100, 320)
    }

    @Test
    fun throttleWaitsOnlyTheRemainingTime() {
        val throttle = FrameThrottle(500)
        assertEquals(0L, throttle.delayFor(1000))
        throttle.mark(1000)
        assertEquals(300L, throttle.delayFor(1200))
        assertEquals(0L, throttle.delayFor(2000))
    }

    @Test
    fun removesRowPaddingEvenWhenLastRowHasNone() {
        val source = ByteBuffer.wrap(byteArrayOf(1, 2, 9, 9, 3, 4))
        val target = ByteBuffer.allocate(4)
        PixelRows.copy(source, rowStride = 4, rowBytes = 2, rows = 2, target = target)
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), target.array())
        assertEquals(4, target.remaining())
        assertEquals(0, source.position())
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsShortBuffer() {
        PixelRows.copy(ByteBuffer.allocate(5), 4, 2, 2, ByteBuffer.allocate(4))
    }

    @Test
    fun pinnedFrameSurvivesNewFrames() {
        val store = FrameStore<String>()
        store.publish("jogo")
        store.pin()
        store.publish("previa")
        assertEquals("jogo", store.visible(live = false))
        assertEquals("previa", store.visible(live = true))
        store.unpin()
        assertEquals("previa", store.visible(live = false))
    }

    @Test
    fun clearDropsImagesAndRemovedListenerIsSilent() {
        val store = FrameStore<String>()
        var calls = 0
        val listener: () -> Unit = { calls++ }
        store.addListener(listener)
        store.publish("a")
        store.pin()
        store.clear()
        assertNull(store.visible(live = false))
        assertNull(store.visible(live = true))
        store.removeListener(listener)
        store.publish("b")
        assertEquals(2, calls)
    }
}
