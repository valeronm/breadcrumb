package io.github.valeronm.breadcrumb.domain.recording

import io.github.valeronm.breadcrumb.data.db.TrackPoint
import io.github.valeronm.breadcrumb.domain.MIN
import io.github.valeronm.breadcrumb.domain.flatDistance
import io.github.valeronm.breadcrumb.domain.latAt
import io.github.valeronm.breadcrumb.domain.lonAt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// Points sit in meters east of an origin, on the domain tests' flat-earth stub.
class CorralSweepTest {

    private fun pt(meters: Double, t: Long, northM: Double = 0.0) = TrackPoint(
        trackId = 1,
        latitude = latAt(northM),
        longitude = lonAt(meters),
        altitude = null,
        accuracy = null,
        speed = null,
        bearing = null,
        timestamp = t,
    )

    private fun walk(fromM: Double, paceMPerMin: Double, startT: Long, seconds: Int): List<TrackPoint> =
        (0 until seconds / 5).map { i -> pt(fromM + paceMPerMin * i / 12.0, startT + i * 5_000L) }

    private fun linger(centerM: Double, startT: Long, seconds: Int, jitterM: Double = 10.0): List<TrackPoint> =
        (0 until seconds / 5).map { i -> pt(centerM + if (i % 2 == 0) jitterM else -jitterM, startT + i * 5_000L) }

    private fun sweep(points: List<TrackPoint>) =
        CorralSweep.detect(points, EdgeStayDetector.BRIEF_STOP.corral, flatDistance)

    @Test
    fun `a steady walk has no corral`() {
        assertTrue(sweep(walk(0.0, 80.0, 0, 600)).isEmpty())
    }

    @Test
    fun `lingering at the end of a walk is one corral`() {
        val corral = sweep(walk(0.0, 80.0, 0, 600) + linger(820.0, 10 * MIN, 180)).single()
        // The approach's last fixes already sit within the radius, so entry may come early.
        assertTrue(corral.entryTs in (9 * MIN)..(10 * MIN))
        assertEquals(lonAt(820.0), corral.centroid.lon, 55.0 / 100_000.0)
    }

    @Test
    fun `a two minute linger with walking on both sides reads as transit`() {
        assertTrue(sweep(walk(0.0, 80.0, 0, 600) + linger(820.0, 10 * MIN, 120) + walk(840.0, 80.0, 12 * MIN, 600)).isEmpty())
    }

    @Test
    fun `a stop shorter than half a minute is no corral`() {
        assertTrue(sweep(linger(0.0, 0, 25)).isEmpty())
    }

    @Test
    fun `poking past the corral and returning within the confirm window keeps one corral`() {
        val found = sweep(linger(0.0, 0, 120) + linger(80.0, 2 * MIN, 20, jitterM = 0.0) + linger(0.0, 140_000L, 120))
        val corral = found.single()
        assertEquals(0L, corral.entryTs)
        assertEquals(255_000L, corral.exitTs)
    }

    @Test
    fun `a fix beyond the hard radius ends the corral immediately`() {
        val found = sweep(linger(0.0, 0, 120) + walk(200.0, 80.0, 2 * MIN, 600))
        assertEquals(115_000L, found.single().exitTs)
    }

    @Test
    fun `two nearby corrals a short stroll apart merge into one`() {
        val found = sweep(linger(0.0, 0, 600) + walk(20.0, 80.0, 10 * MIN, 60) + linger(100.0, 11 * MIN, 600))
        val corral = found.single()
        assertEquals(0L, corral.entryTs)
        assertEquals(21 * MIN - 5_000L, corral.exitTs)
    }

    @Test
    fun `corrals far apart stay separate`() {
        val found = sweep(linger(0.0, 0, 600) + walk(50.0, 80.0, 10 * MIN, 600) + linger(850.0, 20 * MIN, 600))
        assertEquals(2, found.size)
    }

    @Test
    fun `a silence resuming in the corral counts as time inside it`() {
        val found = sweep(linger(0.0, 0, 20) + linger(0.0, 9 * MIN, 20))
        assertEquals(0L, found.single().entryTs)
        assertEquals(9 * MIN + 15_000L, found.single().exitTs)
    }

    @Test
    fun `a silence resuming elsewhere ends the corral at the last fix before it`() {
        val found = sweep(linger(0.0, 0, 120) + walk(600.0, 80.0, 30 * MIN, 600))
        assertEquals(115_000L, found.single().exitTs)
    }

    @Test
    fun `a corral running to the end of the track exits at the final fix`() {
        val track = walk(0.0, 80.0, 0, 600) + linger(820.0, 10 * MIN, 180)
        assertEquals(track.last().timestamp, sweep(track).single().exitTs)
    }

    @Test
    fun `ignored points do not form or extend a corral`() {
        val noisy = linger(820.0, 10 * MIN, 180).map { it.copy(ignored = true) }
        assertTrue(sweep(walk(0.0, 80.0, 0, 600) + noisy).isEmpty())
    }

    @Test
    fun `a slow arced walk passing through is a transit, not a corral`() {
        // Swings 40 m to either side while gaining 15 m a minute, above the 10 the gate allows.
        val arc = (0 until 14 * 12).map { i ->
            pt(15.0 * i / 12.0, i * 5_000L, northM = if (i % 12 < 6) 40.0 else -40.0)
        }
        assertTrue(sweep(arc).isEmpty())
    }

    @Test
    fun `a track with too little to sweep has no corral`() {
        assertTrue(sweep(emptyList()).isEmpty())
        assertTrue(sweep(listOf(pt(0.0, 0))).isEmpty())
    }

    @Test
    fun `one-second sampling keeps the corral's bounds`() {
        val dense = (0 until 600).map { i -> pt(i * 85.0 / 60.0, i * 1_000L) } +
            (0 until 180).map { i -> pt(850.0 + if (i % 2 == 0) 10.0 else -10.0, 10 * MIN + i * 1_000L) }
        val corral = sweep(dense).single()
        assertTrue(corral.entryTs in (9 * MIN)..(10 * MIN))
        assertEquals(dense.last().timestamp, corral.exitTs)
    }
}
