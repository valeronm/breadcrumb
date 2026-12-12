package io.github.valeronm.breadcrumb.domain.recording

/**
 * What GPS is doing for the open track, as the no-fix guard judges it: a search that runs its window
 * without one accepted fix (indoors on an activity-recognition false positive, or parked underground)
 * hands GPS off to a cheap resume signal — significant motion, a passive fix from another app, a lost
 * Wi-Fi network, or an activity transition. Consecutive failed searches back off
 * ([NoFixGuard.backoffMs]) so pacing around indoors doesn't degenerate into GPS-always-on; only
 * motion-triggered retries respect that gate, since each of the others is evidence in itself. A
 * give-up after accepted fixes gates no retry, because leaving the cover fires significant motion.
 *
 * A value belongs to one open track, so a new track starts its searches with no failures behind it.
 * Clocks are monotonic (the recorder passes elapsedRealtime), and the side effects — stopping and
 * starting location updates, arming sensors — stay in the service.
 */
sealed interface Gps {

    /** GPS is asked for and not yet started: a search that never started is not timed as though it had. */
    data object Requested : Gps

    /** A search is under way and may be given up on. */
    sealed interface Running : Gps {

        /**
         * Whether the search has run [giveUpMs] with nothing accepted, measured from its start or its
         * last accepted fix; [giveUpMs] ≤ 0 disables the guard. **A [Motion.Moving] verdict vetoes the
         * give-up**: it is positive evidence that fixes are arriving and the sky is visible, so the
         * guard's premise — GPS cannot get a fix here — is false. The guard is *likelier* to reach
         * that state on a carrier than anywhere else: only fixes that passed the quality gates count
         * as accepted, so a journey whose fixes are all rejected against a pedestrian ceiling starves
         * the guard despite perfect reception, and turning GPS off there would lose exactly the
         * journey the cross-check exists to keep. [Motion.Stopped] gives up like [Motion.Unknown], a
         * standstill being no reason to keep a fruitless search running.
         *
         * **Until the search's first fix the window is [firstFixWaitMs]** when that is positive: a fix
         * of any kind ends it, since even one the accuracy gate rejects proves the sky is visible.
         * The wait never outlasts [giveUpMs] counted from the search's start.
         */
        fun shouldGiveUp(
            nowMs: Long,
            giveUpMs: Long,
            motion: Motion = Motion.Unknown,
            firstFixWaitMs: Long = 0L,
        ): Boolean =
            giveUpMs > 0 && motion !is Motion.Moving && when (this) {
                is Searching -> {
                    val firstFixWaitOver = firstFixWaitMs > 0 && waitFromMs?.let { nowMs - it >= firstFixWaitMs } == true
                    firstFixWaitOver || nowMs - startedMs >= giveUpMs
                }

                is Live -> nowMs - lastAcceptedMs >= giveUpMs
            }

        /** GPS handed off at [nowMs]. */
        fun gaveUp(nowMs: Long): Suspended
    }

    /**
     * A search running since [startedMs] with no accepted fix. [waitFromMs] is when the wait for its
     * first fix runs from, and null once a fix of any kind arrived. [failedSearches] counts the track's
     * searches that ended with nothing since its last accepted fix.
     */
    data class Searching(val startedMs: Long, val waitFromMs: Long?, val failedSearches: Int) : Running {

        override fun gaveUp(nowMs: Long): Suspended {
            val failed = failedSearches + 1
            return Suspended(failed, nowMs + NoFixGuard.backoffMs(failed))
        }
    }

    /** Fixes are being accepted; [lastAcceptedMs] is the latest. */
    data class Live(val lastAcceptedMs: Long) : Running {

        override fun gaveUp(nowMs: Long): Suspended = Suspended(failedSearches = 0, retryFromMs = nowMs)
    }

    /**
     * GPS is handed off to the resume signals; a motion-triggered retry waits until [retryFromMs].
     * It stays handed off until a new search actually starts, not when one is asked for.
     */
    data class Suspended(val failedSearches: Int, val retryFromMs: Long) : Gps {

        /** Whether a resume signal should start a search at [nowMs]. Only motion respects the backoff. */
        fun maySearch(nowMs: Long, respectBackoff: Boolean): Boolean = !respectBackoff || nowMs >= retryFromMs
    }

    /** Whether a search is under way that has seen no fix of any kind yet. */
    val waitingForFirstFix: Boolean get() = this is Searching && waitFromMs != null

    /** A GPS request started at [nowMs]: a new stretch of movement, or a retry. */
    fun searchStarted(nowMs: Long): Searching {
        val failed = when (this) {
            is Searching -> failedSearches
            is Suspended -> failedSearches
            is Live, Requested -> 0
        }
        return Searching(startedMs = nowMs, waitFromMs = nowMs, failedSearches = failed)
    }

    /** How long the search waited, when a fix arriving at [nowMs] is its first; null otherwise. */
    fun firstFixWaited(nowMs: Long): Long? = if (waitingForFirstFix) nowMs - (this as Searching).startedMs else null

    /** A fix arrived, accepted or not: the receiver can see the sky. */
    fun received(): Gps = if (this is Searching) copy(waitFromMs = null) else this

    /** A fix passed the quality gates at [nowMs]; the receiver is clearly converged. */
    fun accepted(nowMs: Long): Gps = when (this) {
        is Running -> Live(nowMs)
        is Suspended -> copy(failedSearches = 0)
        Requested -> this
    }

    /** The first-fix wait run again from [nowMs], or null where none is running to restart. */
    fun restartedWait(nowMs: Long, firstFixWaitMs: Long): Gps? =
        if (waitingForFirstFix && firstFixWaitMs > 0) (this as Searching).copy(waitFromMs = nowMs) else null
}
