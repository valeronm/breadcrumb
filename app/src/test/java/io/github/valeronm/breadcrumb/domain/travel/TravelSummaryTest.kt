package io.github.valeronm.breadcrumb.domain.travel

import io.github.valeronm.breadcrumb.data.db.Place
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.asEnds
import io.github.valeronm.breadcrumb.domain.atlas.CityAtlas
import io.github.valeronm.breadcrumb.domain.atlas.TestCity
import io.github.valeronm.breadcrumb.domain.atlas.TwinTowns
import io.github.valeronm.breadcrumb.domain.atlas.atlasCityAt
import io.github.valeronm.breadcrumb.domain.atlas.atlasOf
import io.github.valeronm.breadcrumb.domain.atlas.testCity
import io.github.valeronm.breadcrumb.domain.flatDistance
import io.github.valeronm.breadcrumb.domain.places.PlaceCategory
import io.github.valeronm.breadcrumb.domain.places.PlaceClusterer
import io.github.valeronm.breadcrumb.domain.timeline.StayDeriver
import io.github.valeronm.breadcrumb.domain.timeline.StayDeriver.TrackEnd
import io.github.valeronm.breadcrumb.domain.timeline.atlasPoint
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * What a journey is named after, and what it counts towards — the half of naming that needs the
 * clusters' cities and a places table, as against [TravelNamingTest]'s ranking of a map someone else
 * built.
 *
 * Fixtures put three towns east of the neutral origin, far enough apart that each names itself, and
 * drive a journey over them by hand: a [TravelDeriver.Travel] is built directly rather than derived,
 * so a failure here is about naming rather than about which nights were away.
 */
class TravelSummaryTest {

    private val hometown = testCity("Hometown", 0.0, pop = 40)
    private val seaside = testCity("Seaside", 60_000.0, pop = 30)
    private val hillTown = testCity("Hill town", 120_000.0, pop = 25, country = "YY")
    private val atlas = atlasOf(hometown, seaside, hillTown)

    private val hour = 3_600_000L
    private fun at(city: TestCity) = Coordinate(city.lat, city.lon)
    private fun atlasCity(city: TestCity) = atlas.atlasCityAt(city)

    private var nextId = 0L

    private fun place(label: String, city: TestCity, category: PlaceCategory?) = Place(
        id = ++nextId, label = label, lat = city.lat, lon = city.lon,
        createdAt = 0L, radiusM = 400.0, category = category?.code,
    )

    private fun track(from: TestCity, to: TestCity, startedAt: Long, endedAt: Long) =
        TrackEnd(++nextId, startedAt, endedAt, at(from), at(to))

    /** A journey over [clusterStayMs], running for a day from an arbitrary epoch. */
    private fun travel(clusterStayMs: Map<Int, Long>, span: LongRange = 0L..(24 * hour)) =
        TravelDeriver.Travel(
            firstNight = java.time.LocalDate.of(2024, 5, 2),
            lastNight = java.time.LocalDate.of(2024, 5, 2),
            firstNightAt = span.first,
            lastNightAt = span.last,
            leftHomeAt = null,
            reachedHomeAt = null,
            windowStart = span.first,
            windowEnd = span.last,
            clusterStayMs = clusterStayMs,
        )

    private fun summarize(
        travel: TravelDeriver.Travel,
        clusters: List<Coordinate>,
        places: List<Place> = emptyList(),
        tracks: List<TrackEnd> = emptyList(),
        atlas: CityAtlas = this.atlas,
    ): TravelNaming.Summary {
        val derivation = StayDeriver.Derivation(
            emptyList(),
            PlaceClusterer.cluster(clusters.asEnds(), distance = flatDistance, seeds = PlaceClusterer.seedsOf(places)),
        )
        return TravelNaming.summarize(
            listOf(travel),
            TravelDeriver.Timeline(derivation, tracks),
            TravelNaming.ClusterNames(places) { atlas.naming(it.atlasPoint.lat, it.atlasPoint.lon, flatDistance) },
        ).single()
    }

    @Test fun `a journey is named after the cities its clusters sit in`() {
        val summary = summarize(
            travel(mapOf(0 to 20 * hour, 1 to 5 * hour)),
            listOf(at(seaside), at(hillTown)),
        )

        assertEquals(listOf("Seaside", "Hill town"), summary.destinations)
        assertEquals(setOf(atlasCity(seaside), atlasCity(hillTown)), summary.cities)
        assertEquals(setOf("XX", "YY"), summary.countries)
    }

    @Test fun `two towns sharing a name in one country count as two cities`() {
        val summary = summarize(
            travel(mapOf(0 to 5 * hour, 1 to 5 * hour)),
            listOf(at(TwinTowns.north), at(TwinTowns.south)),
            atlas = TwinTowns.atlas,
        )

        assertEquals(2, summary.cities.size)
    }

    @Test fun `a person's place keeps its own name, a hotel does not`() {
        val places = listOf(
            place("Mum's", hillTown, PlaceCategory.FRIENDS_FAMILY),
            place("Hotel Grand", seaside, PlaceCategory.TRAVEL),
        )
        // Seeded clusters come first and in pin order, so cluster 0 is Mum's and 1 the hotel.
        val summary = summarize(
            travel(mapOf(0 to 5 * hour, 1 to 20 * hour)),
            listOf(at(hillTown), at(seaside)),
            places,
        )

        assertEquals(listOf("Seaside", "Mum's"), summary.destinations)
        // The city is still the city, whatever the journey chose to call the stop in it.
        assertEquals(setOf(atlasCity(seaside), atlasCity(hillTown)), summary.cities)
    }

    @Test fun `the road is not a place on it`() {
        // A three-hour stop at a service area would clear the floor and name the journey after a
        // town nobody saw; it counts for nothing, though the country it sits in still counts.
        val places = listOf(place("Motorway services", hillTown, PlaceCategory.SERVICE_AREA))
        val summary = summarize(
            travel(mapOf(0 to 3 * hour, 1 to 20 * hour)),
            listOf(at(hillTown), at(seaside)),
            places,
        )

        assertEquals(listOf("Seaside"), summary.destinations)
        assertEquals(setOf(atlasCity(seaside)), summary.cities)
        assertEquals(setOf("XX", "YY"), summary.countries)
    }

    @Test fun `a day walking a city counts as time in it`() {
        // The shape of on-foot recording: minutes of stays, hours of tracks, all inside one city.
        val walking = (0 until 6).map { i ->
            track(seaside, seaside, startedAt = i * 3 * hour, endedAt = i * 3 * hour + 2 * hour)
        }
        val summary = summarize(
            travel(mapOf(0 to 10 * 60_000L)), // ten minutes of pauses
            listOf(at(seaside)),
            tracks = walking,
        )

        assertEquals(listOf("Seaside"), summary.destinations)
    }

    @Test fun `the drive between two places counts for neither`() {
        val summary = summarize(
            travel(mapOf(0 to 20 * 60_000L, 1 to 20 * 60_000L)),
            listOf(at(seaside), at(hillTown)),
            tracks = listOf(track(seaside, hillTown, startedAt = hour, endedAt = 5 * hour)),
        )

        // Four hours on the road, and neither end earns the two hours a name takes; the longest
        // stay names it rather than leaving the journey anonymous.
        assertEquals(1, summary.destinations.size)
    }

    @Test fun `the city time map keeps what the naming floor drops`() {
        val summary = summarize(
            travel(mapOf(0 to 20 * hour, 1 to hour / 2)),
            listOf(at(seaside), at(hillTown)),
        )

        // Half an hour is not a destination, but it is still half an hour spent somewhere.
        assertEquals(listOf("Seaside"), summary.destinations)
        assertEquals(
            mapOf(atlasCity(seaside) to 20 * hour, atlasCity(hillTown) to hour / 2),
            summary.timeByCity,
        )
    }

    @Test fun `two clusters in one city are one entry in the city time map`() {
        // A hotel and a car park a kilometre apart: two clusters, one city, one place someone went.
        val nearSeaside = Coordinate(seaside.lat, seaside.lon + 0.01)
        val summary = summarize(
            travel(mapOf(0 to 3 * hour, 1 to 4 * hour)),
            listOf(at(seaside), nearSeaside),
        )

        assertEquals(mapOf(atlasCity(seaside) to 7 * hour), summary.timeByCity)
    }

    @Test fun `the road contributes nothing to the city time map`() {
        val places = listOf(place("Motorway services", hillTown, PlaceCategory.SERVICE_AREA))
        val summary = summarize(
            travel(mapOf(0 to 3 * hour, 1 to 20 * hour)),
            listOf(at(hillTown), at(seaside)),
            places,
        )

        assertEquals(mapOf(atlasCity(seaside) to 20 * hour), summary.timeByCity)
    }

    @Test fun `a person's place credits the city it sits in, not their name`() {
        // The naming keeps "Mum's" (the visit is the destination); the city map answers where the
        // journey went, and Mum lives somewhere.
        val places = listOf(place("Mum's", hillTown, PlaceCategory.FRIENDS_FAMILY))
        val summary = summarize(
            travel(mapOf(0 to 5 * hour)),
            listOf(at(hillTown)),
            places,
        )

        assertEquals(listOf("Mum's"), summary.destinations)
        assertEquals(mapOf(atlasCity(hillTown) to 5 * hour), summary.timeByCity)
    }

    @Test fun `a same-city track's credit is clipped to the journey's window`() {
        val summary = summarize(
            travel(mapOf(0 to 10 * 60_000L), span = 0L..(24 * hour)),
            listOf(at(seaside)),
            tracks = listOf(track(seaside, seaside, startedAt = 20 * hour, endedAt = 30 * hour)),
        )

        // Ten minutes of pauses plus the four in-window hours of a track that runs six past it.
        assertEquals(mapOf(atlasCity(seaside) to (4 * hour + 10 * 60_000L)), summary.timeByCity)
    }

    @Test fun `a track's ends at the road are the road`() {
        val places = listOf(place("Motorway services", hillTown, PlaceCategory.SERVICE_AREA))
        val summary = summarize(
            travel(mapOf(1 to 20 * hour)),
            listOf(at(hillTown), at(seaside)),
            places,
            tracks = listOf(track(hillTown, hillTown, startedAt = hour, endedAt = 5 * hour)),
        )

        assertEquals(mapOf(atlasCity(seaside) to 20 * hour), summary.timeByCity)
    }

    @Test fun `tracks outside the journey's own window are not its time`() {
        val summary = summarize(
            travel(mapOf(0 to 10 * 60_000L), span = 0L..(6 * hour)),
            listOf(at(seaside)),
            tracks = listOf(track(seaside, seaside, startedAt = 20 * hour, endedAt = 28 * hour)),
        )

        // Eight hours in Seaside, all of it after the journey ended: the journey keeps only the
        // stay it actually held, which is under the floor and survives as the sole fallback.
        assertEquals(listOf("Seaside"), summary.destinations)
        assertEquals(10 * 60_000L, summary.travel.clusterStayMs.values.single())
    }
}
