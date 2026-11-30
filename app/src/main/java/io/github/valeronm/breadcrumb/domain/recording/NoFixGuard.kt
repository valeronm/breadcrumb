package io.github.valeronm.breadcrumb.domain.recording

import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.TrackGroup

/**
 * Pure state machine for the no-fix give-up guard: a GPS probe that runs its window
 * without one accepted fix (indoors on an activity-recognition false positive, or parked
 * underground) turns GPS off to wait for a cheap resume signal — significant motion, a passive fix
 * from another app, a lost Wi-Fi network, or an activity transition. Consecutive failed probes back
 * off ([retryBaseMs] × 2^(failures−1), capped at [retryCapMs]) so pacing around indoors doesn't
 * degenerate into GPS-always-on; only motion-triggered retries respect that gate, since each of the
 * others is evidence in itself. A give-up after accepted fixes gates no retry, because leaving the
 * cover fires significant motion. Android-free like [ActivityGate]: clocks are injected (the
 * recorder passes elapsedRealtime), and the side effects — stopping/starting location updates,
 * arming sensors — stay in [io.github.valeronm.breadcrumb.location.LocationRecordingService].
 */
class NoFixGuard(
    private val retryBaseMs: Long = RETRY_BASE_MS,
    private val retryCapMs: Long = RETRY_CAP_MS,
) {

    /** True while GPS is handed off to the resume signals (track still active, GPS off). */
    var suspended = false
        private set

    private var probeStartedMs = 0L
    private var firstFixWaitFromMs = 0L
    private var lastAcceptedMs: Long? = null
    private var fixSinceProbe = false
    private var failedProbes = 0
    private var nextProbeAllowedMs = 0L

    /** A GPS request just started — a new stretch of movement, or a retry probe. */
    fun onProbeStarted(nowMs: Long) {
        probeStartedMs = nowMs
        firstFixWaitFromMs = nowMs
        lastAcceptedMs = null
        fixSinceProbe = false
        suspended = false
    }

    /**
     * A fix arrived, accepted or not: the receiver can see the sky. Returns how long the probe
     * waited for it when it is the probe's first, and null otherwise.
     */
    fun onFixReceived(nowMs: Long): Long? {
        val first = !fixSinceProbe
        fixSinceProbe = true
        return if (first) nowMs - probeStartedMs else null
    }

    val waitingForFirstFix: Boolean get() = !fixSinceProbe

    /** A fix passed the quality gates; the receiver is clearly converged. */
    fun onFixAccepted(nowMs: Long) {
        lastAcceptedMs = nowMs
        fixSinceProbe = true
        failedProbes = 0
    }

    /**
     * Whether the current probe has run [giveUpMs] with nothing accepted — measured from the probe
     * start or the last accepted fix, whichever is later, so a long mid-track signal loss counts
     * too; [giveUpMs] ≤ 0 disables the guard. **A [Motion.Moving] verdict vetoes the give-up**: it
     * is positive evidence that fixes are arriving and the sky is visible, so the guard's premise —
     * GPS cannot get a fix here — is simply false. The guard is *likelier* to reach that state on a
     * carrier than anywhere else: [onFixAccepted] sees only fixes that passed the quality gates, so
     * a journey whose fixes are all rejected against a pedestrian ceiling starves the guard despite
     * perfect reception, and turning GPS off there would lose exactly the journey the cross-check
     * exists to keep. [Motion.Stopped] gives up like [Motion.Unknown], a standstill being no reason
     * to keep a fruitless probe running.
     *
     * **Until the probe's first fix the window is [firstFixWaitMs]** when that is positive: a fix of
     * any kind ends it, since even one the accuracy gate rejects proves the sky is visible.
     * The wait never outlasts [giveUpMs] counted from the probe's start.
     */
    fun shouldGiveUp(
        nowMs: Long,
        giveUpMs: Long,
        motion: Motion = Motion.Unknown,
        firstFixWaitMs: Long = 0L,
    ): Boolean {
        val firstFixWaitOver =
            !fixSinceProbe && firstFixWaitMs > 0 && nowMs - firstFixWaitFromMs >= firstFixWaitMs
        return giveUpMs > 0 &&
            !suspended &&
            motion !is Motion.Moving &&
            (firstFixWaitOver || nowMs - maxOf(probeStartedMs, lastAcceptedMs ?: probeStartedMs) >= giveUpMs)
    }

    /** False when no wait for a first fix is running. */
    fun restartFirstFixWait(nowMs: Long, firstFixWaitMs: Long): Boolean {
        if (firstFixWaitMs <= 0 || suspended || fixSinceProbe) return false
        firstFixWaitFromMs = nowMs
        return true
    }

    /**
     * Suspend, counting the probe as failed unless it had accepted fixes. Returns how long
     * motion-triggered retries are gated.
     */
    fun onGaveUp(nowMs: Long): Long {
        suspended = true
        if (lastAcceptedMs != null) {
            nextProbeAllowedMs = nowMs
            return 0L
        }
        failedProbes++
        val backoffMs = (retryBaseMs shl (failedProbes - 1).coerceAtMost(2)).coerceAtMost(retryCapMs)
        nextProbeAllowedMs = nowMs + backoffMs
        return backoffMs
    }

    /** Whether a resume signal should start a probe now. Only motion respects the backoff gate. */
    fun shouldProbe(nowMs: Long, respectBackoff: Boolean): Boolean =
        suspended && (!respectBackoff || nowMs >= nextProbeAllowedMs)

    /** The track closed — GPS is off for its own reasons; nothing to resume into. */
    fun onStopped() {
        suspended = false
    }

    /** A new track opened: its probes start with a fresh failure count. */
    fun onTrackOpened() {
        failedProbes = 0
    }

    companion object {
        const val RETRY_BASE_MS = 120_000L
        const val RETRY_CAP_MS = 480_000L

        // Nine in ten GPS starts on tracks that went on to record had a fix of some kind within a minute.
        const val FIRST_FIX_WAIT_MS = 60_000L

        /** Indoor walking is where probes find nothing. */
        fun firstFixWaitFor(activity: ActivityType?): Long =
            if (activity?.trackGroup == TrackGroup.FOOT) FIRST_FIX_WAIT_MS else 0L
    }
}
