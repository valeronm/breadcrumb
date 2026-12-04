package io.github.valeronm.breadcrumb.ui.map

import org.junit.Assert.assertEquals
import org.junit.Test

class FrameFitTest {

    @Test
    fun `a frame still loading is not fitted, even under a new key`() {
        assertEquals(FrameFit.NONE, frameFit(changed = true, complete = false, framedWhole = true))
    }

    @Test
    fun `the first complete frame jumps into place, even under the key it opened with`() {
        assertEquals(FrameFit.JUMP, frameFit(changed = false, complete = true, framedWhole = false))
    }

    @Test
    fun `a new frame after a complete one glides from the view shown`() {
        assertEquals(FrameFit.GLIDE, frameFit(changed = true, complete = true, framedWhole = true))
    }

    @Test
    fun `an unchanged complete frame leaves the camera be`() {
        assertEquals(FrameFit.NONE, frameFit(changed = false, complete = true, framedWhole = true))
    }
}
