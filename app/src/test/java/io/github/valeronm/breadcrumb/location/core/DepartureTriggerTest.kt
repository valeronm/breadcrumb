package io.github.valeronm.breadcrumb.location.core

import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.MeasuredPosition
import io.github.valeronm.breadcrumb.domain.ORIGIN_LAT
import io.github.valeronm.breadcrumb.domain.lonAt
import io.github.valeronm.breadcrumb.domain.recording.DepartureWatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * How a start is noticed when Play Services reports none — which aboard a train is every start there
 * is, because activity recognition describes the body and a seated passenger is genuinely still.
 *
 * Three triggers answer one question ([io.github.valeronm.breadcrumb.domain.recording.DepartureWatch]) by
 * different means, and what these cases pin is the wiring between them: which are armed under which
 * switches, what a position is worth, and — the part no single file states — where each is torn down
 * again. A trigger left armed under a running track is not a wrong answer; it is a standing request
 * beside a live GPS one, which is the cost this whole design is judged on.
 */
class DepartureTriggerTest : ActivityIngestFixture() {

    private fun triggers(
        fence: Boolean = false,
        continuous: Boolean = false,
        motion: Boolean = false,
        wifi: Boolean = false,
    ) = settings.copy(triggers = DepartureTriggers(fence, continuous, motion, wifi))

    private val anchorBurst = Effect.StartDepartureProbe(
        DepartureTriggers.MOTION_INTERVAL_MS,
        DepartureTriggers.ANCHOR_WINDOW_MS,
    )

    /** A probe delivery [eastM] of the origin. */
    private fun probeAt(eastM: Double, accuracyM: Double = 10.0) =
        MeasuredPosition(Coordinate(ORIGIN_LAT, lonAt(eastM)), accuracyM)

    // --- Which triggers go up, and from where -----------------------------------

    @Test fun `each trigger is armed only when it is switched on`() {
        assertEquals(
            listOf(Effect.ArmDepartureFence(from = null), anchorBurst),
            ActivityIngest(ingest).onArmed(T0, triggers(fence = true)),
        )
        assertEquals(
            listOf(Effect.StartDepartureProbe(DepartureTriggers.CONTINUOUS_INTERVAL_MS, durationMs = 0)),
            ActivityIngest(ingest).onArmed(T0, triggers(continuous = true)),
        )
        assertEquals(
            listOf(anchorBurst, Effect.ArmSignificantMotion),
            ActivityIngest(ingest).onArmed(T0, triggers(motion = true)),
        )
        assertEquals(listOf(anchorBurst), ActivityIngest(ingest).onArmed(T0, triggers(wifi = true)))
        // Every trigger off is a recorder that will not notice a departure at all — which is the
        // user's to choose, and must not quietly leave one of them running.
        assertTrue(ActivityIngest(ingest).onArmed(T0, triggers()).isEmpty())
    }

    @Test fun `a stop arms the fence at the last good fix`() {
        reading(ActivityType.WALKING, atMs = T0)
        fix(atMs = T0 + 1_000, eastM = 0.0)
        // A walking pace: ten metres in ten seconds. Covering it in one would be a jump the
        // WALKING ceiling rejects, leaving the fence on the fix before it.
        fix(atMs = T0 + 11_000, eastM = 10.0)

        val effects = stop(atMs = T0 + 12_000)

        val anchor = effects.filterIsInstance<Effect.ArmDepartureFence>().single().from
        assertEquals(ORIGIN_LAT, anchor?.lat ?: 0.0, 1e-9)
        assertEquals(lonAt(10.0), anchor?.lon ?: 0.0, 1e-9)
    }

    @Test fun `a stop with a fix of its own needs no burst`() {
        startWalking()

        val out = stop(T0 + MINUTE)

        assertTrue(
            "the anchor is the recorder's own last good fix",
            out.none { it is Effect.StartDepartureProbe },
        )
    }

    /**
     * The GNSS-starved case, and the one a fence is the only thing that can notice: a stop with no
     * fix behind it still asks to be watched, handing the anchor to the platform's last known.
     */
    @Test fun `a stop with no fix behind it still asks to be watched, from nowhere of its own`() {
        reading(ActivityType.WALKING, atMs = T0)

        val effects = stop(atMs = T0 + 3_000)

        assertNull(effects.filterIsInstance<Effect.ArmDepartureFence>().single().from)
    }

    /**
     * Arming has no fix of its own, so the fence goes up on whatever the platform last saw — which
     * can be hours old. **A fence registered where the phone no longer is sits already outside
     * itself**, and `EXIT` fires only on inside→outside, so it has no transition left to make and
     * reports nothing however far the phone then travels. The burst ends that class of failure, and
     * the second registration replaces the first on the one fence id.
     */
    @Test fun `an anchorless arming buys a burst, and re-arms the fence on what it finds`() {
        assertEquals(
            listOf(Effect.ArmDepartureFence(from = null), anchorBurst, Effect.ArmSignificantMotion),
            core.onArmed(T0, settings),
        )

        assertEquals(
            listOf(
                Effect.ArmDepartureFence(Coordinate(ORIGIN_LAT, lonAt(0.0))),
                // The burst asked one question and has its answer.
                Effect.StopDepartureProbe,
            ),
            probeFix(probeAt(0.0), T0 + 5_000, settings),
        )
    }

    /**
     * The false fire this rule ended: a burst's first position can land hundreds of meters coarse,
     * and a fence re-centred on it sits already outside itself — the exit a minute later measures
     * the anchor's error, not a departure, and opens a track nothing moved for. So a coarse
     * position anchors only the watch, whose bars absorb the error; the fence keeps whatever it was
     * armed from, and the burst runs on until a position sharp enough to centre it arrives.
     */
    @Test fun `a coarse first position leaves the fence alone and the burst running`() {
        core.onArmed(T0, settings)

        assertTrue(probeFix(probeAt(0.0, accuracyM = 300.0), T0 + 5_000, settings).isEmpty())

        assertEquals(
            listOf(
                Effect.ArmDepartureFence(Coordinate(ORIGIN_LAT, lonAt(20.0))),
                Effect.StopDepartureProbe,
            ),
            probeFix(probeAt(20.0, accuracyM = 15.0), T0 + 20_000, settings),
        )
    }

    @Test fun `the standing request is not torn down by the position that anchors the watch`() {
        val continuous = triggers(fence = true, continuous = true)
        core.onArmed(T0, continuous)

        val out = probeFix(probeAt(0.0), T0 + 5_000, continuous)

        assertTrue("the fence is re-centred", out.any { it is Effect.ArmDepartureFence })
        assertFalse(
            "and the continuous trigger survives its own first delivery",
            out.contains(Effect.StopDepartureProbe),
        )
    }

    // --- What a signal buys -----------------------------------------------------

    @Test fun `motion while idle buys a burst of positions, and re-arms the sensor`() {
        core.onArmed(T0, settings)

        assertEquals(
            listOf(signalBurst, Effect.ArmSignificantMotion),
            core.onResumeSignal(ResumeSignal.MOTION, E0, settings),
        )
    }

    @Test fun `a lost Wi-Fi network while idle buys a burst of positions`() {
        val wifi = triggers(wifi = true)
        core.onArmed(T0, wifi)

        assertEquals(listOf(signalBurst), core.onResumeSignal(ResumeSignal.WIFI_LOST, E0, wifi))
    }

    @Test fun `a lost Wi-Fi network buys nothing when that trigger is switched off`() {
        val off = triggers(fence = true, motion = true)
        core.onArmed(T0, off)

        assertTrue(core.onResumeSignal(ResumeSignal.WIFI_LOST, E0, off).isEmpty())
    }

    @Test fun `a burst a signal bought outlives the position that anchors the watch`() {
        core.onArmed(T0, settings)
        probeFix(probeAt(0.0, accuracyM = 300.0), T0 + 5_000, settings)
        core.onResumeSignal(ResumeSignal.WIFI_LOST, E0, settings)

        val out = probeFix(probeAt(20.0, accuracyM = 15.0), T0 + 20_000, settings)

        assertEquals(listOf(Effect.ArmDepartureFence(Coordinate(ORIGIN_LAT, lonAt(20.0)))), out)
    }

    @Test fun `an anchor burst that found nothing does not stop a standing request started after it`() {
        core.onArmed(T0, triggers(fence = true))
        val continuous = triggers(fence = true, continuous = true)
        core.onArmed(T0 + 120_000, continuous)

        val out = probeFix(probeAt(0.0), T0 + 125_000, continuous)

        assertFalse(out.contains(Effect.StopDepartureProbe))
    }

    @Test fun `neither motion nor a lost Wi-Fi network is worth asking about while a track is running`() {
        reading(ActivityType.WALKING, T0)

        assertTrue(core.onResumeSignal(ResumeSignal.MOTION, E0, settings).isEmpty())
        assertTrue(core.onResumeSignal(ResumeSignal.WIFI_LOST, E0, settings).isEmpty())
    }

    @Test fun `motion buys nothing when that trigger is switched off`() {
        val off = triggers(fence = true)
        core.onArmed(T0, off)

        assertTrue(core.onResumeSignal(ResumeSignal.MOTION, E0, off).isEmpty())
    }

    /**
     * With both position triggers on there is one request and one window between them, so a burst
     * would have to rebuild the standing request at its own cadence — and then stop it outright when
     * its window lapsed, leaving the continuous trigger silently dead until the next stop. The
     * cadence a burst would buy is not worth that, and positions are already arriving.
     */
    @Test fun `neither signal buys a burst while the standing request is already running`() {
        val both = triggers(fence = true, continuous = true, motion = true, wifi = true)
        core.onArmed(T0, both)

        assertTrue(core.onResumeSignal(ResumeSignal.MOTION, E0, both).isEmpty())
        assertTrue(core.onResumeSignal(ResumeSignal.WIFI_LOST, E0, both).isEmpty())
    }

    /**
     * A close stops GPS, which disarms the resume signals wholesale — so without this the motion
     * trigger dies exactly when the recorder settles into the idle state it is meant to watch.
     */
    @Test fun `a closed track leaves the motion trigger armed`() {
        startWalking()

        val out = stop(T0 + MINUTE)

        assertTrue(out.contains(Effect.StopGps))
        assertTrue(
            "the arm must survive the stop that precedes it",
            out.indexOf(Effect.ArmSignificantMotion) > out.indexOf(Effect.StopGps),
        )
    }

    // --- What a position is worth -----------------------------------------------

    @Test fun `a probe position past the margin starts a stretch, one inside it does not`() {
        core.onArmed(T0, settings)
        // The anchorless case: the first position establishes where the phone is.
        probeFix(probeAt(0.0), T0, settings)

        val near = probeFix(probeAt(100.0), T0 + 30_000, settings)
        assertTrue("still inside the margin", near.isEmpty())

        val far = probeFix(probeAt(1_000.0), T0 + 60_000, settings)
        assertTrue(Effect.EnsureGps in far)
    }

    @Test fun `a probe position decides nothing once the watch has been torn down`() {
        core.onArmed(T0, settings)
        probeFix(probeAt(0.0), T0, settings)
        // Each of these stops the watch; a delivery can outlive the request that asked for it.
        reading(ActivityType.WALKING, T0 + 10_000)
        stop(T0 + 20_000)
        reading(ActivityType.WALKING, T0 + 30_000)

        assertTrue(probeFix(probeAt(50_000.0), T0 + 40_000, settings).isEmpty())
    }

    // --- Opening on the trigger alone -------------------------------------------

    @Test fun `a departure starts a Moving stretch and stops watching`() {
        val effects = departure(nowMs = T0, settings = settings)

        assertTrue(effects.contains(Effect.EnsureGps))
        assertTrue("no reading has named it", core.watchingArrival)
        assertTrue(effects.contains(Effect.DisarmDepartureFence))
        assertTrue(effects.contains(Effect.StopDepartureProbe))
    }

    @Test fun `a departure while recording is not news`() {
        reading(ActivityType.WALKING, atMs = T0)

        assertTrue(departure(nowMs = T0 + 1_000, settings = settings).isEmpty())
    }

    /**
     * The reconciliation this trigger cannot ship without. Play Services announces that the user
     * *became* still and never says so again, so a track opened while the gate still believes STILL
     * has no stop edge left to spend — the STILL that ends the journey would be no change at all.
     */
    @Test fun `a STILL after a departure closes the track it opened`() {
        departure(nowMs = T0, settings = settings)
        fix(T0 + 1_000, 0.0)

        val effects = stop(atMs = T0 + 60_000)

        assertTrue(effects.contains(Effect.StopGps))
        assertTrue(effects.any { it is Effect.CloseTrack })
        assertFalse(core.recording)
    }

    @Test fun `a STILL from before a departure leaves the track it opened running`() {
        departure(nowMs = T0, settings = settings)
        fix(T0 + 1_000, 0.0)

        val replayed = stop(atMs = T0 + MINUTE, eventTimeMs = T0 - 10 * MINUTE)

        assertTrue(replayed.none { it is Effect.CloseTrack })
        assertTrue(core.recording)
        assertTrue("a stop made after the departure still ends it", stop(atMs = T0 + 2 * MINUTE).any { it is Effect.CloseTrack })
    }

    @Test fun `a STILL replayed from an overnight stop leaves the track running`() {
        departure(nowMs = T0, settings = settings)
        fix(T0 + 1_000, 0.0)

        val replayed = stop(atMs = T0 + MINUTE, eventTimeMs = T0 - 8 * HOUR)

        assertTrue(replayed.none { it is Effect.CloseTrack })
    }

    @Test fun `a STILL from before a departure leaves the track running after a newer reading`() {
        departure(nowMs = T0, settings = settings)
        fix(T0 + 1_000, 0.0)
        reading(ActivityType.DRIVING, T0 + 30_000)

        val replayed = stop(atMs = T0 + MINUTE, eventTimeMs = T0 - 10 * MINUTE)

        assertTrue(replayed.none { it is Effect.CloseTrack })
    }

    /**
     * Movement returning is a departure that has already happened, and the ground is back under
     * continuous observation — so the triggers come down for the same reason they do when a track
     * opens. Left armed, the fence would sit on the last stop's anchor for the whole of the next
     * stretch, and a standing probe would keep asking for positions alongside a live GPS request.
     */
    @Test fun `movement returning after a stop tears the triggers down too`() {
        startWalking()
        stop(T0 + MINUTE)

        val out = reading(ActivityType.WALKING, T0 + MINUTE + 10_000)

        assertTrue(out.contains(Effect.DisarmDepartureFence))
        assertTrue(out.contains(Effect.StopDepartureProbe))
        // The departure they were watching for has happened, and GPS is back on for it.
        assertTrue(out.contains(Effect.EnsureGps))
    }

    /**
     * The one log line the whole trigger is judged by. A departure's own dispatch stops the watch,
     * so a verdict held there was erased by the very pass it described — the dispatcher read back
     * Dormant, and the fence-vs-probe latency comparison never accrued a probe side.
     */
    @Test fun `a departure's verdict survives the pass that acts on it`() {
        core.onArmed(T0, settings)
        probeFix(probeAt(0.0), T0 + 5_000, settings)

        val out = probeFix(probeAt(500.0), T0 + 20_000, settings)

        assertTrue(out.contains(Effect.EnsureGps))
        assertTrue(core.lastProbeVerdict is DepartureWatch.Verdict.Departed)
    }
}
