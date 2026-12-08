package io.github.valeronm.breadcrumb.ui.map

import io.github.valeronm.breadcrumb.domain.Coordinate
import org.junit.Assert.assertEquals
import org.junit.Test

class StayFrameTest {

    @Test fun `a stay frames its ends padded fifty meters each way and its place's circle`() {
        val arrival = Coordinate(1.0, -2.0)
        val departure = Coordinate(1.0001, -2.0)
        val place = OverviewPlace(marker = PlaceMarker(Coordinate(1.00005, -2.0)), key = "c:1", visits = 0, radiusM = 150.0)

        val frame = stayFrame(listOf(arrival, departure), listOf(place))

        val expected = listOf(arrival, departure).flatMap { square(it, 50.0) } + square(place.marker.location, 150.0)
        assertEquals(expected, frame)
    }

    @Test fun `a stay with no known end frames its place's circle`() {
        val place = OverviewPlace(marker = PlaceMarker(Coordinate(1.0, -2.0)), key = "c:1", visits = 0, radiusM = 150.0)

        assertEquals(square(place.marker.location, 150.0), stayFrame(emptyList(), listOf(place)))
    }

    private fun square(center: Coordinate, radiusM: Double) =
        listOf(offsetMeters(center, radiusM, radiusM), offsetMeters(center, -radiusM, -radiusM))
}
