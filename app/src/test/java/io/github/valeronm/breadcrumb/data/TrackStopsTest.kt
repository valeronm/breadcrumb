package io.github.valeronm.breadcrumb.data

import io.github.valeronm.breadcrumb.data.db.NO_TRACK
import io.github.valeronm.breadcrumb.data.db.Track
import io.github.valeronm.breadcrumb.data.db.TrackPoint
import io.github.valeronm.breadcrumb.data.db.TrackStop
import io.github.valeronm.breadcrumb.domain.ActivityType
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TrackStopsTest {

    private val test = TestDb()
    private val repository get() = test.repository
    private val dao get() = test.dao

    @After fun tearDown() = test.close()

    @Test fun `finishing a walk stores the stop inside it`() = runTest {
        val id = record(walkStandWalk(NO_TRACK))

        val stop = dao.stopsFor(id).single()
        assertCovers(stop, STAND_FROM, STAND_TO)
        assertTrue("the fixes kept arriving", stop.slow)
        assertFalse(stop.gap)
    }

    @Test fun `a silence that ends where it began is stored as a gap`() = runTest {
        val id = record(walkSilenceWalk(NO_TRACK))

        val stop = dao.stopsFor(id).single()
        assertCovers(stop, STAND_FROM, STAND_TO)
        assertTrue("no fix arrived inside it", stop.gap)
    }

    @Test fun `a split leaves the stop with the half that holds it`() = runTest {
        val id = record(walkStandWalk(NO_TRACK))
        val stored = storedStops(id)

        val split = repository.splitTrack(id, STAND_TO + 100_000L)!!

        assertEquals(stored, dao.stopsFor(id))
        assertEquals(emptyList<TrackStop>(), dao.stopsFor(split.secondId))
    }

    @Test fun `undoing a split stores the reunited track's stops`() = runTest {
        val id = record(walkStandWalk(NO_TRACK))
        val stored = storedStops(id)
        val split = repository.splitTrack(id, (STAND_FROM + STAND_TO) / 2)!!
        assertEquals(emptyList<TrackStop>(), dao.stopsFor(id))

        repository.unsplitTracks(id, split)

        assertEquals(stored, dao.stopsFor(id))
    }

    @Test fun `a merge stores the stops of the track it makes`() = runTest {
        val later = record(walkStandWalk(NO_TRACK))
        val earlier = test.walk(TEST_START - 600_000L, 0, 5)

        val merged = repository.mergeTracks(earlier, later)!!

        assertCovers(dao.stopsFor(merged).single(), STAND_FROM, STAND_TO)
    }

    @Test fun `a restored track has its stops stored`() = runTest {
        repository.insertBackupTracks(
            listOf(
                Track(activityType = ActivityType.WALKING.name, startedAt = TEST_START, endedAt = END) to
                    walkStandWalk(NO_TRACK),
            ),
        )

        assertCovers(dao.stopsFor(dao.allTrackIds().single()).single(), STAND_FROM, STAND_TO)
    }

    @Test fun `purging a track deletes its stops`() = runTest {
        val id = record(walkStandWalk(NO_TRACK))
        storedStops(id)

        dao.purgeTrack(id)

        assertEquals(emptyList<TrackStop>(), dao.stopsFor(id))
    }

    @Test fun `stop groups hold the stops of kept tracks only`() = runTest {
        val kept = record(walkStandWalk(NO_TRACK))
        val deleted = record(walkStandWalk(NO_TRACK).map { it.copy(timestamp = it.timestamp + 3_600_000L) }, TEST_START + 3_600_000L)
        storedStops(deleted)
        repository.deleteTrack(deleted)

        val groups = repository.stopGroups()

        assertEquals(listOf(kept), groups.flatMap { g -> g.members.map { it.trackId } })
        assertEquals(ActivityType.WALKING, groups.single().members.single().activity)
    }

    @Test fun `the sweep stores stops for a track that has none`() = runTest {
        val id = record(walkStandWalk(NO_TRACK))
        val stored = storedStops(id)
        dao.deleteStopsFor(id)

        repository.sweeps.stats()

        assertEquals(stored, dao.stopsFor(id))
    }

    @Test fun `the sweep replaces stops an older rule found`() = runTest {
        val id = record(walkStandWalk(NO_TRACK))
        val stored = storedStops(id)
        dao.insertStops(listOf(stored.single().copy(startTs = TEST_START + 10_000L, endTs = TEST_START + 70_000L)))

        repository.sweeps.stats()

        assertEquals(stored, dao.stopsFor(id))
    }

    @Test fun `the sweep rewrites only the tracks whose stored stops disagree`() = runTest {
        record(walkStandWalk(NO_TRACK))
        val emptied = record(walkStandWalk(NO_TRACK).map { it.copy(timestamp = it.timestamp + 3_600_000L) }, TEST_START + 3_600_000L)
        storedStops(emptied)
        dao.deleteStopsFor(emptied)

        assertEquals(1, repository.sweeps.stats())
    }

    private suspend fun storedStops(id: Long) = dao.stopsFor(id).also { assertEquals(1, it.size) }

    private suspend fun record(points: List<TrackPoint>, startedAt: Long = TEST_START): Long {
        val id = repository.startTrack(ActivityType.WALKING, startedAt)
        repository.addPoints(points.map { it.copy(trackId = id) })
        repository.finishTrack(id, points.last().timestamp)
        return id
    }

    private fun walkStandWalk(trackId: Long): List<TrackPoint> {
        val out = test.walkPoints(trackId, 0, WALK, fromLat = 1.0)
        val standLat = out.last().latitude
        val stand = (0 until STAND).map { i ->
            test.point(trackId, WALK + i, lat = standLat + if (i % 2 == 0) JITTER else -JITTER).copy(speed = 0f)
        }
        val back = test.walkPoints(trackId, WALK + STAND, WALK, fromLat = standLat + 0.000126)
        return out + stand + back
    }

    private fun walkSilenceWalk(trackId: Long): List<TrackPoint> =
        walkStandWalk(trackId).filterIndexed { i, _ -> i <= WALK || i >= WALK + STAND - 1 }

    private fun assertCovers(stop: TrackStop, from: Long, to: Long) =
        assertTrue("stop ${stop.startTs}..${stop.endTs} covers $from..$to", stop.startTs <= from + 10_000L && stop.endTs >= to - 10_000L)

    private companion object {
        const val WALK = 20
        const val STAND = 15
        const val JITTER = 0.000018 // ~2 m
        const val STAND_FROM = TEST_START + WALK * 10_000L
        const val STAND_TO = TEST_START + (WALK + STAND - 1) * 10_000L
        const val END = TEST_START + (2 * WALK + STAND - 1) * 10_000L
    }
}
