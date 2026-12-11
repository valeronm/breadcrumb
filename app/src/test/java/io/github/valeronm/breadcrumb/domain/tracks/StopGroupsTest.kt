package io.github.valeronm.breadcrumb.domain.tracks

import io.github.valeronm.breadcrumb.data.db.Place
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.flatDistance
import io.github.valeronm.breadcrumb.domain.latAt
import io.github.valeronm.breadcrumb.domain.lonAt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class StopGroupsTest {

    private fun stop(eastM: Double, minute: Int, northM: Double = 0.0) =
        StopGroups.Member(minute.toLong(), minute * 60_000L, Coordinate(latAt(northM), lonAt(eastM)), ActivityType.DRIVING)

    private fun groups(stops: List<StopGroups.Member>) = StopGroups.of(stops, flatDistance)

    private fun StopGroups.Group.minutes() = members.map { (it.startTs / 60_000L).toInt() }.toSet()

    @Test fun `stops within the radius of one another form one group`() {
        val found = groups(listOf(stop(0.0, 1), stop(10.0, 2, northM = 5.0), stop(15.0, 3)))

        assertEquals(listOf(setOf(1, 2, 3)), found.map { it.minutes() })
    }

    @Test fun `the stop with the most stops in reach seeds the group`() {
        val found = groups(listOf(stop(0.0, 1), stop(20.0, 2), stop(40.0, 3)))

        assertEquals(setOf(1, 2, 3), found.single().minutes())
        assertEquals(2L * 60_000L, found.single().seed.startTs)
    }

    @Test fun `a queue along a road breaks into groups no wider than twice the radius`() {
        val queue = (0..20).map { stop(it * 10.0, it) }

        val found = groups(queue)

        assertTrue("more than one group: ${found.size}", found.size > 1)
        for (group in found) {
            for (a in group.members) {
                for (b in group.members) {
                    val apart = flatDistance.meters(a.at.lat, a.at.lon, b.at.lat, b.at.lon)
                    assertTrue("$apart m apart within one group", apart <= 2 * StopGroups.RADIUS_M)
                }
            }
        }
    }

    @Test fun `every stop lands in exactly one group`() {
        val stops = (0 until 60).map { stop(Random(it).nextDouble(0.0, 400.0), it, Random(it + 100).nextDouble(0.0, 400.0)) }

        val found = groups(stops)

        assertEquals((0 until 60).toList(), found.flatMap { it.minutes() }.sorted())
    }

    @Test fun `the groups do not depend on the order the stops come in`() {
        val stops = (0 until 40).map { stop((it % 7) * 15.0, it, (it / 7) * 15.0) }

        val inOrder = groups(stops).map { it.minutes() }.toSet()
        val shuffled = groups(stops.shuffled(Random(7))).map { it.minutes() }.toSet()

        assertTrue("several groups: ${inOrder.size}", inOrder.size > 1)
        assertEquals(inOrder, shuffled)
    }

    @Test fun `a tie for most stops in reach goes to the earlier stop`() {
        val found = groups(listOf(stop(20.0, 2), stop(0.0, 1)))

        assertEquals(60_000L, found.single().seed.startTs)
    }

    private fun place(eastM: Double, radiusM: Double, label: String? = "Named") = Place(label = label, lat = latAt(0.0), lon = lonAt(eastM), createdAt = 0L, radiusM = radiusM)

    @Test fun `a group with any stop inside a named place's radius is kept`() {
        val straddling = groups(listOf(stop(0.0, 1), stop(20.0, 2)))
        val outside = groups(listOf(stop(500.0, 3)))

        val kept = StopGroups.inNamedPlaces(straddling + outside, listOf(place(eastM = -60.0, radiusM = 70.0)), flatDistance)

        assertEquals(listOf(setOf(1, 2)), kept.map { it.minutes() })
    }

    @Test fun `each place is judged by its own radius`() {
        val found = groups(listOf(stop(100.0, 1)))

        assertEquals(0, StopGroups.inNamedPlaces(found, listOf(place(eastM = 0.0, radiusM = 90.0)), flatDistance).size)
        assertEquals(1, StopGroups.inNamedPlaces(found, listOf(place(eastM = 0.0, radiusM = 110.0)), flatDistance).size)
    }

    @Test fun `a place without a name does not count`() {
        val found = groups(listOf(stop(0.0, 1)))

        assertEquals(0, StopGroups.inNamedPlaces(found, listOf(place(eastM = 0.0, radiusM = 100.0, label = null)), flatDistance).size)
    }
}
