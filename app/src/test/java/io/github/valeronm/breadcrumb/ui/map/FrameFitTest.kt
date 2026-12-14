package io.github.valeronm.breadcrumb.ui.map

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameFitTest {

    @Test
    fun `a frame still loading is not fitted, even under a new key`() {
        assertFalse(refitsFrame(changed = true, complete = false, framedWhole = true))
    }

    @Test
    fun `the first complete frame glides in from the view the map opened on, even under the key it opened with`() {
        assertTrue(refitsFrame(changed = false, complete = true, framedWhole = false))
    }

    @Test
    fun `a new frame after a complete one glides from the view shown`() {
        assertTrue(refitsFrame(changed = true, complete = true, framedWhole = true))
    }

    @Test
    fun `an unchanged complete frame leaves the camera be`() {
        assertFalse(refitsFrame(changed = false, complete = true, framedWhole = true))
    }
}
