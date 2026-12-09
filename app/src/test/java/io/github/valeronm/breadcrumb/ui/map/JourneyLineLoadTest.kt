package io.github.valeronm.breadcrumb.ui.map

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import io.github.valeronm.breadcrumb.data.AWAIT_TIMEOUT_MS
import io.github.valeronm.breadcrumb.data.JourneyLine
import io.github.valeronm.breadcrumb.data.JourneyPolylines
import io.github.valeronm.breadcrumb.data.TEST_START
import io.github.valeronm.breadcrumb.data.TestDb
import io.github.valeronm.breadcrumb.data.db.TrackSummary
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
class JourneyLineLoadTest {

    @get:Rule
    val compose = createComposeRule()

    private val test = TestDb()

    @After fun tearDown() = test.close()

    @Test fun `switching to a day with as many tracks never reports the last day's lines complete`() {
        val polylines = JourneyPolylines(test.repository)
        val (monday, tuesday) = runBlocking {
            val first = test.walk(TEST_START, 0, 5)
            val second = test.walk(TEST_START + TimeUnit.DAYS.toMillis(1), 0, 5, lonOffset = 0.5)
            val summaries = test.dao.summariesOnce()
            listOf(first, second).map { id -> summaries.filter { it.id == id } }
        }
        var tracks by mutableStateOf(monday)
        val completeLoads = mutableListOf<Pair<List<TrackSummary>, List<JourneyLine>>>()
        compose.setContent {
            val load = rememberJourneyLines(polylines, tracks, clearOnReload = true)
            if (load.complete) completeLoads += tracks to load.lines
        }
        compose.waitUntil(AWAIT_TIMEOUT_MS) { completeLoads.isNotEmpty() }

        compose.runOnIdle { tracks = tuesday }
        compose.waitForIdle()
        compose.waitUntil(AWAIT_TIMEOUT_MS) { completeLoads.last().first == tuesday }

        completeLoads.forEach { (asked, lines) -> assertEquals(asked.map { it.id }, lines.map { it.trackId }) }
    }
}
