package io.github.valeronm.breadcrumb.ui.maptab

import org.junit.Assert.assertEquals
import org.junit.Test

class CardOpeningTest {

    private val closed = CardOpening()

    @Test fun `only a card opened by a tap is left out of what covers the map`() {
        assertEquals(false, closed.toggled(block = null).countsAsCover)
        assertEquals(true, closed.countsAsCover)
        assertEquals(true, closed.toggled(MapRecorder.Off).countsAsCover)
    }

    @Test fun `a working recorder's card stays closed until tapped`() {
        assertEquals(false, closed.open(block = null))
        assertEquals(true, closed.toggled(block = null).open(block = null))
    }

    @Test fun `a second tap on the icon closes it`() {
        assertEquals(closed, closed.toggled(block = null).toggled(block = null))
    }

    @Test fun `a tap outside closes a card opened by hand`() {
        assertEquals(closed, closed.toggled(block = null).tappedOutside())
    }

    @Test fun `a block opens the card without a tap`() {
        for (block in listOf(MapRecorder.Off, MapRecorder.Setup, MapRecorder.Stalled)) assertEquals("$block", true, closed.open(block))
    }

    @Test fun `a tap outside leaves a block's card open`() {
        assertEquals(true, closed.tappedOutside().open(MapRecorder.Stalled))
    }

    @Test fun `a tap on the icon closes a block's card, which stays closed`() {
        val dismissed = closed.toggled(MapRecorder.Off)

        assertEquals(CardOpening(tapped = false, dismissed = MapRecorder.Off), dismissed)
        assertEquals(false, dismissed.open(MapRecorder.Off))
        assertEquals(false, dismissed.at(MapRecorder.Off).open(MapRecorder.Off))
    }

    @Test fun `a dismissed block's card opens on a tap and closes on the next`() {
        val dismissed = CardOpening(dismissed = MapRecorder.Off)
        val reopened = dismissed.toggled(MapRecorder.Off)

        assertEquals(true, reopened.open(MapRecorder.Off))
        assertEquals(dismissed, reopened.toggled(MapRecorder.Off))
    }

    @Test fun `a card opened by hand before a block arrived is dismissed by the tap that closes it`() {
        val tapped = closed.toggled(block = null)

        assertEquals(false, tapped.toggled(MapRecorder.Stalled).open(MapRecorder.Stalled))
    }

    @Test fun `another block opens the card whatever was dismissed`() {
        assertEquals(true, CardOpening(dismissed = MapRecorder.Off).open(MapRecorder.Setup))
    }

    @Test fun `a block left and entered anew opens the card again`() {
        val dismissed = CardOpening(dismissed = MapRecorder.Stalled)

        assertEquals(true, dismissed.at(block = null).open(MapRecorder.Stalled))
        assertEquals(true, dismissed.at(MapRecorder.Off).at(MapRecorder.Stalled).open(MapRecorder.Stalled))
    }

    @Test fun `a closed block's card opened again by a tap closes when the block is cured`() {
        val reopened = closed.toggled(MapRecorder.Off).toggled(MapRecorder.Off)
        assertEquals(true, reopened.open(MapRecorder.Off))

        assertEquals(false, reopened.at(block = null).open(block = null))
    }

    @Test fun `a working recorder's card opened by a tap stays open when a stall begins`() {
        assertEquals(true, closed.toggled(block = null).at(MapRecorder.Stalled).tapped)
    }
}
