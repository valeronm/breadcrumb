package io.github.valeronm.breadcrumb.ui.map

import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.tracks.StopGroups
import org.junit.Assert.assertEquals
import org.junit.Test

class StopGroupLayerTest {

    private fun member(minute: Int, activity: ActivityType?) = StopGroups.Member(minute.toLong(), minute * 60_000L, Coordinate(1.0, 2.0), activity)

    private fun group(vararg members: StopGroups.Member) = StopGroups.Group(members.first(), members.toList())

    @Test fun `a group of three stops is drawn as a dot per stop, a ring and its count`() {
        val features = stopGroupFeatures(listOf(group(member(1, ActivityType.WALKING), member(2, ActivityType.DRIVING), member(3, ActivityType.CYCLING)))).features().orEmpty()

        assertEquals(
            listOf("WALKING", "DRIVING", "CYCLING"),
            features.filter { it.hasProperty(STOP_ACTIVITY_KEY) }.map { it.getStringProperty(STOP_ACTIVITY_KEY) },
        )
        assertEquals(
            listOf(1L, 2L, 3L),
            features.filter { it.hasProperty(STOP_ACTIVITY_KEY) }.map { it.getNumberProperty(STOP_TRACK_KEY).toLong() },
        )
        assertEquals(listOf("Polygon"), features.filter { it.hasProperty(STOP_GROUP_HUE_KEY) }.map { it.geometry()!!.type() })
        assertEquals(listOf(3), features.filter { it.hasProperty(STOP_GROUP_COUNT_KEY) }.map { it.getNumberProperty(STOP_GROUP_COUNT_KEY).toInt() })
    }

    @Test fun `a lone stop is drawn as a dot without a ring or count`() {
        val features = stopGroupFeatures(listOf(group(member(1, ActivityType.WALKING)))).features().orEmpty()

        assertEquals(listOf("WALKING"), features.map { it.getStringProperty(STOP_ACTIVITY_KEY) })
    }
}
