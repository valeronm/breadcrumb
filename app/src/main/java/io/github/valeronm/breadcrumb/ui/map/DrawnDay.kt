package io.github.valeronm.breadcrumb.ui.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember

/** [complete] is false only for a first day still loading, with nothing drawn before it to hold. */
internal data class DrawnDay<T : Any>(val value: T, val complete: Boolean)

/** A day goes on a map whole: the last [ready] day stays drawn while the next one loads. */
internal fun <T : Any> drawnDay(last: T?, current: T, ready: Boolean): DrawnDay<T> =
    if (ready || last == null) DrawnDay(current, ready) else DrawnDay(last, complete = true)

@Composable
internal fun <T : Any> rememberDrawnDay(current: T, ready: Boolean): DrawnDay<T> {
    val last = remember { LastDrawn<T>() }
    val drawn = drawnDay(last.value, current, ready)
    SideEffect { if (drawn.complete) last.value = drawn.value }
    return drawn
}

/** Plain rather than snapshot state: what it holds is read only by the composition that replaces it. */
private class LastDrawn<T : Any> {
    var value: T? = null
}
