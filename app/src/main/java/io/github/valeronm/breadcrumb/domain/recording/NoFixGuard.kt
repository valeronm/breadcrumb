package io.github.valeronm.breadcrumb.domain.recording

import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.TrackGroup

/** The no-fix guard's figures; the states it moves through are [Gps]. */
object NoFixGuard {
    const val RETRY_BASE_MS = 120_000L
    const val RETRY_CAP_MS = 480_000L

    // Nine in ten GPS starts on tracks that went on to record had a fix of some kind within a minute.
    const val FIRST_FIX_WAIT_MS = 60_000L

    /** Indoor walking is where searches find nothing. */
    fun firstFixWaitFor(activity: ActivityType?): Long =
        if (activity?.trackGroup == TrackGroup.FOOT) FIRST_FIX_WAIT_MS else 0L

    /** How long a motion-triggered retry waits after [failedSearches] searches in a row found nothing. */
    fun backoffMs(failedSearches: Int): Long =
        (RETRY_BASE_MS shl (failedSearches - 1).coerceAtMost(2)).coerceAtMost(RETRY_CAP_MS)
}
