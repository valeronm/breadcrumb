package io.github.valeronm.breadcrumb.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.valeronm.breadcrumb.data.export.BackupRepositories
import io.github.valeronm.breadcrumb.data.export.GoogleTimelineImporter
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.places.PlaceCategory
import io.github.valeronm.breadcrumb.domain.places.PlaceOrigin
import io.github.valeronm.breadcrumb.domain.places.placeCategory
import io.github.valeronm.breadcrumb.domain.places.placeOrigin
import io.github.valeronm.breadcrumb.domain.tracks.IgnoreReason
import io.github.valeronm.breadcrumb.domain.tracks.TrackOrigin
import io.github.valeronm.breadcrumb.domain.tracks.TrackSettle
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.StringReader
import java.time.Instant
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
class GoogleTimelineImportTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val target = TestDb()
    private val places = PlaceRepository(context, target.db)
    private val repositories = BackupRepositories(
        tracks = target.repository,
        places = places,
        derivation = DerivationStore(context, target.db),
    )

    @After fun tearDown() = target.close()

    private fun iso(ms: Long) = Instant.ofEpochMilli(ms).toString()

    private fun activity(startMs: Long, endMs: Long, fromLat: Double, toLat: Double, type: String = "WALKING") =
        """{"startTime":"${iso(startMs)}","endTime":"${iso(endMs)}","activity":{"start":{"latLng":"$fromLat°, -2.0°"},""" +
            """"end":{"latLng":"$toLat°, -2.0°"},"topCandidate":{"type":"$type"}}}"""

    private fun visit(startMs: Long, lat: Double, semanticType: String, endMs: Long = startMs + 60_000, placeId: String = "home") =
        """{"startTime":"${iso(startMs)}","endTime":"${iso(endMs)}","visit":{"hierarchyLevel":0,"topCandidate":""" +
            """{"placeId":"$placeId","semanticType":"$semanticType","placeLocation":{"latLng":"$lat°, -2.0°"}}}}"""

    private fun path(startMs: Long, fromLat: Double, count: Int) =
        """{"startTime":"${iso(startMs)}","endTime":"${iso(startMs + count * 60_000L)}","timelinePath":[""" +
            (1..count).joinToString(",") {
                """{"point":"${fromLat + it * 0.001}°, -2.0°","time":"${iso(startMs + it * 60_000L)}"}"""
            } +
            "]}"

    private fun doc(vararg segments: String) = """{"semanticSegments":[${segments.joinToString(",")}]}"""

    private suspend fun import(json: String, onProgress: (Int, Int?) -> Unit = { _, _ -> }) = GoogleTimelineImporter.import(
        StringReader(json),
        repositories,
        placeLabel = { if (it == PlaceCategory.HOME) "Home" else "Work" },
        maxAccuracyM = 50f,
        nowMs = TEST_START,
        onProgress = onProgress,
    )

    private val out = TEST_START
    private val back = TEST_START + 3 * 3_600_000L

    private val twoTripsAndAHome = doc(
        visit(out - 3_600_000L, 1.0, "HOME", endMs = out),
        activity(out, out + 11 * 60_000L, 1.0, 1.011),
        path(out, 1.0, 10),
        path(out + 60 * 60_000L, 1.011, 3),
        activity(back, back + 11 * 60_000L, 1.011, 1.0, type = "IN_BUS"),
        visit(out + 11 * 60_000L, 1.011, "UNKNOWN", endMs = back, placeId = "cafe"),
        visit(back + 11 * 60_000L, 1.0, "HOME"),
        """{"startTime":"bad","endTime":"bad","activity":{}}""",
    )

    @Test fun `each activity becomes a Google Timeline track with its stats settled`() = runTest {
        val summary = import(twoTripsAndAHome)
        assertEquals(2, summary.tracks)
        assertEquals(1, summary.skipped)
        val tracks = target.repository.exportTracks()
        assertEquals(listOf("WALKING", "TRANSIT"), tracks.map { it.activityType })
        tracks.forEach {
            assertEquals(TrackOrigin.GOOGLE_TIMELINE.code, it.source)
            target.assertStatsMatchPoints(it.id)
        }
        assertEquals(12, target.dao.allPointsFor(tracks[0].id).size)
        assertEquals(2, target.dao.allPointsFor(tracks[1].id).size)
    }

    private suspend fun placeRow(googleId: String) = target.db.placeDao().allPlaces().single { it.id == idOf(googleId) }

    private suspend fun idOf(googleId: String) =
        target.db.placeIdentityDao().all().singleOrNull { it.externalId == googleId }?.placeId

    private suspend fun googleIds() = target.db.placeIdentityDao().all().map { it.externalId }.toSet()

    @Test fun `every Google place is a place row, and only a home the visits agree on is named`() = runTest {
        val summary = import(twoTripsAndAHome)
        assertEquals(2, summary.places)
        val home = placeRow("home")
        assertEquals("Home", home.label)
        assertEquals(PlaceCategory.HOME, home.placeCategory)
        assertEquals(PlaceOrigin.GOOGLE_TIMELINE, home.placeOrigin)
        val cafe = placeRow("cafe")
        assertNull(cafe.label)
        assertNull(cafe.category)
    }

    @Test fun `each trip end is stated to the visit Google joined it to`() = runTest {
        import(twoTripsAndAHome)
        val (outbound, inbound) = target.repository.exportTracks()
        val home = placeRow("home").id
        val cafe = placeRow("cafe").id
        assertEquals(home to cafe, outbound.startPlaceId to outbound.endPlaceId)
        assertEquals(cafe to home, inbound.startPlaceId to inbound.endPlaceId)
    }

    @Test fun `deleting a place clears the ends stated to it, and undoing it states them again`() = runTest {
        import(twoTripsAndAHome)
        val cafe = placeRow("cafe")
        val removal = places.delete(cafe)
        val (outbound, inbound) = target.repository.exportTracks()
        assertNull(outbound.endPlaceId)
        assertNull(inbound.startPlaceId)
        DerivedConsistency.assertMatchesFreshDerive(target.db, back + TimeUnit.DAYS.toMillis(1))

        places.restore(removal)
        val (outboundAgain, inboundAgain) = target.repository.exportTracks()
        assertEquals(cafe, placeRow("cafe"))
        assertEquals(cafe.id, outboundAgain.endPlaceId)
        assertEquals(cafe.id, inboundAgain.startPlaceId)
        DerivedConsistency.assertMatchesFreshDerive(target.db, back + TimeUnit.DAYS.toMillis(1))
    }

    @Test fun `naming an imported place writes the name onto its row`() = runTest {
        import(twoTripsAndAHome)
        val cafe = placeRow("cafe")
        places.save(cafe.copy(label = "Cafe", source = PlaceOrigin.MANUAL.code))
        val named = placeRow("cafe")
        assertEquals(cafe.id, named.id)
        assertEquals("Cafe", named.label)
    }

    @Test fun `the stays are derived exactly as a fresh pass would derive them`() = runTest {
        import(twoTripsAndAHome)
        DerivedConsistency.assertMatchesFreshDerive(target.db, back + TimeUnit.DAYS.toMillis(1))
    }

    @Test fun `a sample the walk could not have reached is stored as a jump and left out of the distance`() = runTest {
        val farSample = """{"startTime":"${iso(out)}","endTime":"${iso(out + 3 * 60_000L)}","timelinePath":[""" +
            """{"point":"1.001°, -2.0°","time":"${iso(out + 60_000L)}"},""" +
            """{"point":"1.05°, -2.0°","time":"${iso(out + 2 * 60_000L)}"}]}"""
        import(doc(activity(out, out + 3 * 60_000L, 1.0, 1.002), farSample))
        val track = target.repository.exportTracks().single()
        val points = target.dao.allPointsFor(track.id)
        assertEquals(listOf(null, null, IgnoreReason.JUMP.code, null), points.map { it.ignoreReason })
        target.assertStatsMatchPoints(track.id)
        assertTrue(track.distanceMeters < 500.0)
    }

    private val homeCafeShop = doc(
        visit(out - 3_600_000L, 1.0, "HOME", endMs = out),
        activity(out, out + 11 * 60_000L, 1.0, 1.011),
        visit(out + 11 * 60_000L, 1.011, "UNKNOWN", endMs = back, placeId = "cafe"),
        activity(back, back + 11 * 60_000L, 1.011, 1.02),
        visit(back + 11 * 60_000L, 1.02, "UNKNOWN", placeId = "shop"),
    )

    @Test fun `a trip a kept track overlaps is skipped, and the other loads`() = runTest {
        val recorded = target.walk(back + 60_000L, 0, 5)
        val summary = import(homeCafeShop)
        assertEquals(1, summary.tracks)
        assertEquals(1, summary.overlapping)
        val tracks = target.repository.exportTracks()
        assertEquals(listOf(TrackOrigin.GOOGLE_TIMELINE.code, TrackOrigin.RECORDED.code), tracks.map { it.source })
        assertEquals(recorded, tracks[1].id)
        DerivedConsistency.assertMatchesFreshDerive(target.db, back + TimeUnit.DAYS.toMillis(1))
    }

    @Test fun `a place only a skipped trip reached is not made`() = runTest {
        target.walk(back + 60_000L, 0, 5)
        val summary = import(homeCafeShop)
        assertEquals(2, summary.places)
        assertEquals(setOf("home", "cafe"), googleIds())
    }

    @Test fun `a trip entered while the import runs keeps its period, and the trip it overlaps is skipped with its place`() = runTest {
        var entered: TrackRepository.ManualTrackResult? = null
        // The import has planned against the history by its first progress report, and inserts after it.
        val summary = import(homeCafeShop) { done, _ ->
            if (done == 0) {
                entered = runBlocking {
                    target.repository.insertManualTrack(
                        ActivityType.DRIVING,
                        TrackRepository.ManualEnd(Coordinate(1.011, -2.0), back + 60_000L),
                        TrackRepository.ManualEnd(Coordinate(1.02, -2.0), back + 5 * 60_000L),
                    )
                }
            }
        }
        assertTrue(entered is TrackRepository.ManualTrackResult.Saved)
        assertEquals(1, summary.tracks)
        assertEquals(1, summary.overlapping)
        assertEquals(
            listOf(TrackOrigin.GOOGLE_TIMELINE.code, TrackOrigin.MANUAL.code),
            target.repository.exportTracks().map { it.source },
        )
        assertEquals(2, summary.places)
        assertEquals(setOf("home", "cafe"), googleIds())
        DerivedConsistency.assertMatchesFreshDerive(target.db, back + TimeUnit.DAYS.toMillis(1))
    }

    @Test fun `a trip its own jump check leaves one good fix is not loaded, nor its place made`() = runTest {
        // ~1.1 km in a minute is no walk: the end is a jump, and the trip would collapse to its start.
        val sprint = doc(
            activity(out, out + 60_000L, 1.0, 1.01),
            visit(out + 60_000L, 1.01, "UNKNOWN", endMs = back, placeId = "far"),
        )
        val summary = import(sprint)
        assertEquals(0, summary.tracks)
        assertTrue(target.repository.exportTracks().isEmpty())
        assertNull(idOf("far"))
    }

    @Test fun `a home stands with no trip loaded there`() = runTest {
        target.walk(out + 60_000L, 0, 5)
        target.walk(back + 60_000L, 5, 0)
        val summary = import(twoTripsAndAHome)
        assertEquals(0, summary.tracks)
        assertEquals(2, summary.overlapping)
        assertEquals(setOf("home"), googleIds())
        DerivedConsistency.assertMatchesFreshDerive(target.db, back + TimeUnit.DAYS.toMillis(1))
    }

    @Test fun `a later export states its trip ends to the rows an earlier one made`() = runTest {
        import(
            doc(
                visit(out - 3_600_000L, 1.0, "HOME", endMs = out),
                activity(out, out + 11 * 60_000L, 1.0, 1.011),
                visit(out + 11 * 60_000L, 1.011, "UNKNOWN", endMs = back, placeId = "cafe"),
            ),
        )
        val cafe = placeRow("cafe")
        val summary = import(homeCafeShop)
        assertEquals(1, summary.tracks)
        assertEquals(1, summary.overlapping)
        assertEquals(1, summary.places)
        assertEquals(cafe, placeRow("cafe"))
        val (_, later) = target.repository.exportTracks()
        assertEquals(cafe.id to placeRow("shop").id, later.startPlaceId to later.endPlaceId)
        DerivedConsistency.assertMatchesFreshDerive(target.db, back + TimeUnit.DAYS.toMillis(1))
    }

    @Test fun `a later export states trip ends at a merged-away Google place to the place kept`() = runTest {
        import(
            doc(
                visit(out - 3_600_000L, 1.0, "HOME", endMs = out),
                activity(out, out + 11 * 60_000L, 1.0, 1.011),
                visit(out + 11 * 60_000L, 1.011, "UNKNOWN", endMs = back, placeId = "cafe"),
            ),
        )
        val ownId = places.create(target.place("Café", 1.0112, -2.0))
        val own = target.db.placeDao().allPlaces().single { it.id == ownId }
        places.merge(own, listOf(placeRow("cafe")))

        val summary = import(homeCafeShop)
        assertEquals(1, summary.places)
        assertEquals(ownId, idOf("cafe"))
        val (outbound, later) = target.repository.exportTracks()
        assertEquals(ownId, outbound.endPlaceId)
        assertEquals(ownId, later.startPlaceId)
        DerivedConsistency.assertMatchesFreshDerive(target.db, back + TimeUnit.DAYS.toMillis(1))
    }

    @Test fun `an imported place is written as the import's until the editor saves it`() = runTest {
        import(twoTripsAndAHome)
        val cafe = placeRow("cafe")
        assertEquals(PlaceOrigin.GOOGLE_TIMELINE, cafe.placeOrigin)
        assertTrue(runCatching { places.save(cafe.copy(label = "Cafe")) }.isFailure)
        places.save(cafe.copy(label = "Cafe", source = PlaceOrigin.MANUAL.code))
        assertEquals(PlaceOrigin.MANUAL, placeRow("cafe").placeOrigin)
    }

    @Test fun `a home the history holds takes Google's trip ends, and its row is not written`() = runTest {
        val ownId = places.create(target.place("Flat", 1.0005, -2.0).copy(category = PlaceCategory.HOME.code))
        val own = target.db.placeDao().allPlaces().single()
        val summary = import(twoTripsAndAHome)
        assertEquals(1, summary.places)
        assertNull(idOf("home"))
        assertEquals(own, target.db.placeDao().allPlaces().single { it.id == ownId })
        val (outbound, inbound) = target.repository.exportTracks()
        assertEquals(ownId, outbound.startPlaceId)
        assertEquals(ownId, inbound.endPlaceId)
        DerivedConsistency.assertMatchesFreshDerive(target.db, back + TimeUnit.DAYS.toMillis(1))
    }

    @Test fun `an untagged place the history holds does not absorb Google's place beside it`() = runTest {
        places.create(target.place("Cafe", 1.011, -2.0))
        import(twoTripsAndAHome)
        val cafe = placeRow("cafe")
        val (outbound, _) = target.repository.exportTracks()
        assertEquals(cafe.id, outbound.endPlaceId)
    }

    @Test fun `a trip ending in a linger keeps its tail, which the overrun rule would take off`() = runTest {
        val steps = (1..40).map { i ->
            val lat = if (i <= 30) 1.0 + i * 0.00018 else 1.0 + 30 * 0.00018 + if (i % 2 == 0) 0.00008 else -0.00008
            """{"point":"$lat°, -2.0°","time":"${iso(out + i * 15_000L)}"}"""
        }
        val path = """{"startTime":"${iso(out)}","endTime":"${iso(out + 41 * 15_000L)}","timelinePath":[""" +
            steps.joinToString(",") + "]}"
        import(doc(activity(out, out + 41 * 15_000L, 1.0, 1.0 + 30 * 0.00018), path))
        val track = target.repository.exportTracks().single()
        val points = target.dao.allPointsFor(track.id)
        assertTrue(points.none { it.ignoreReason == IgnoreReason.EDGE_STAY.code })
        assertEquals(points.last().timestamp, track.endedAt)
        val recorderPlan = TrackSettle.settle(
            points, track.copy(source = TrackOrigin.RECORDED.code), track.endedAt!!, AndroidDistance,
        ).plan
        assertTrue(recorderPlan.ignore.isNotEmpty())
    }

    @Test fun `a file with no readable trip is refused and writes nothing`() = runTest {
        val failure = runCatching { import(doc(visit(out, 1.0, "HOME"))) }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
        assertTrue(target.repository.exportTracks().isEmpty())
        assertTrue(target.db.placeDao().allPlaces().isEmpty())
    }
}
