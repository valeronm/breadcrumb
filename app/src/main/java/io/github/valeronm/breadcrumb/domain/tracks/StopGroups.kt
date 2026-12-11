package io.github.valeronm.breadcrumb.domain.tracks

import io.github.valeronm.breadcrumb.data.db.Place
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.DistanceFn
import io.github.valeronm.breadcrumb.domain.isNamed
import io.github.valeronm.breadcrumb.domain.places.PlaceClusterer
import io.github.valeronm.breadcrumb.domain.recording.ReachBound

/**
 * Stops across tracks grouped where they lie together. The ungrouped stop with the most ungrouped
 * stops within the radius seeds a group of itself and those stops, until none is left, so no group
 * is wider than twice the radius. Stops are not chained by the radius of the next: along a road
 * that strings the queues of several junctions, and the places beside them, into one group. A tie
 * goes to the earlier stop, so the groups do not depend on input order.
 */
object StopGroups {

    const val RADIUS_M = 25.0

    class Member(val trackId: Long, val startTs: Long, val at: Coordinate, val activity: ActivityType?)

    class Group(val seed: Member, val members: List<Member>)

    fun of(stops: List<Member>, distance: DistanceFn): List<Group> {
        val byLat = stops.sortedWith(compareBy({ it.at.lat }, { it.startTs }, { it.trackId }))
        val near = inReach(byLat, distance)
        val free = BooleanArray(byLat.size) { true }
        val count = IntArray(byLat.size) { near[it].size }
        val byTime = byLat.indices.sortedWith(compareBy({ byLat[it].startTs }, { byLat[it].trackId }))
        val groups = mutableListOf<Group>()
        while (true) {
            // A strict comparison keeps the first of equals, which in time order is the earlier stop.
            var seed = -1
            for (i in byTime) if (free[i] && (seed < 0 || count[i] > count[seed])) seed = i
            if (seed < 0) break
            if (count[seed] == 0) {
                // Every stop left is alone; the loop would take them one by one in time order.
                for (i in byTime) if (free[i]) groups += Group(byLat[i], listOf(byLat[i]))
                break
            }
            val members = listOf(seed) + near[seed].filter { free[it] }
            for (m in members) {
                free[m] = false
                for (k in near[m]) count[k]--
            }
            groups += Group(byLat[seed], members.map { byLat[it] }.sortedBy { it.startTs })
        }
        return groups
    }

    /** The groups with at least one stop inside a named place's own radius. */
    fun inNamedPlaces(groups: List<Group>, places: List<Place>, distance: DistanceFn): List<Group> {
        val named = PlaceClusterer.SeedIndex(PlaceClusterer.seedsOf(places.filter { it.isNamed }))
        return groups.filter { group -> group.members.any { named.nearest(it.at.lat, it.at.lon, distance) != null } }
    }

    /** Each stop's neighbors within [RADIUS_M], over stops sorted by latitude. */
    private fun inReach(byLat: List<Member>, distance: DistanceFn): Array<MutableList<Int>> {
        val near = Array(byLat.size) { mutableListOf<Int>() }
        for (i in byLat.indices) {
            val a = byLat[i].at
            val reach = ReachBound.around(a.lat, a.lon, distance)
            val span = reach.latitudeSpan(RADIUS_M)
            for (j in i + 1 until byLat.size) {
                val b = byLat[j].at
                if (b.lat - a.lat > span) break
                if (reach.outOfReach(b.lat, b.lon, RADIUS_M)) continue
                if (distance.meters(a.lat, a.lon, b.lat, b.lon) <= RADIUS_M) {
                    near[i] += j
                    near[j] += i
                }
            }
        }
        return near
    }
}
