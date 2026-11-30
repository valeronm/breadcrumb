package io.github.valeronm.breadcrumb.data

import io.github.valeronm.breadcrumb.data.db.TrackPoint
import io.github.valeronm.breadcrumb.domain.ActivityType
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.math.abs
import kotlin.math.cos

/** What a sweep writes when the history changes under it while it runs. */
@RunWith(RobolectricTestRunner::class)
class HistorySweepsTest {

    private val test = TestDb()
    private val repository get() = test.repository
    private val dao get() = test.dao

    @After fun tearDown() = test.close()

    @Test fun `a track retyped while the sweep runs is settled under its new type`() = runTest {
        val id = driveThenParked()
        assertTrue("driven, the parked drift comes off the path", dao.track(id)!!.ignoredCount > 0)

        var retyped = false
        var walked = -1
        // The sweep has read its list of tracks by its first progress report, and settles them after it.
        repository.sweeps.resettle { _, _ ->
            if (!retyped) {
                retyped = true
                runBlocking {
                    repository.setActivityType(id, ActivityType.WALKING)
                    walked = dao.track(id)!!.ignoredCount
                }
            }
        }

        assertEquals("the retype handed the drift back", 0, walked)
        assertEquals("and the sweep settled the walk as a walk", 0, dao.track(id)!!.ignoredCount)
        test.assertStatsMatchPoints(id)
    }

    /**
     * Five minutes driven, then fifteen parked while the car's settling drift clears the moving bar:
     * the vehicle tuning's activity floor cuts the drift off as an overrun, and a walk's keeps it.
     */
    private suspend fun driveThenParked(): Long {
        val id = repository.startTrack(ActivityType.DRIVING, TEST_START)
        val driven = (0 until 20).map { i -> fix(id, 600.0 * i / 4.0, i, speed = 10f) }
        val parked = (0 until 60).map { i ->
            val phase = (i * 15.0 % 60) / 60
            fix(id, 3000.0 + 30.0 * (1 - abs(2 * phase - 1)), 20 + i, speed = 1f)
        }
        repository.addPoints(driven + parked)
        repository.finishTrack(id, TEST_START + 79 * 15_000L)
        return id
    }

    /** The [step]th fix, 15 s apart, [meters] east of a neutral origin. */
    private fun fix(trackId: Long, meters: Double, step: Int, speed: Float) = TrackPoint(
        trackId = trackId,
        latitude = ORIGIN_LAT,
        longitude = ORIGIN_LON + meters / (METERS_PER_DEGREE * cos(Math.toRadians(ORIGIN_LAT))),
        altitude = null,
        accuracy = 5f,
        speed = speed,
        bearing = null,
        timestamp = TEST_START + step * 15_000L,
    )

    private companion object {
        const val ORIGIN_LAT = 1.0
        const val ORIGIN_LON = -2.0
        const val METERS_PER_DEGREE = 111_320.0
    }
}
