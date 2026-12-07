package io.github.valeronm.breadcrumb.ui.format

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlin.time.Duration

/** For a figure that moves with time but is stated coarsely: the wall clock, read again every [every] while [enabled]. */
@Composable
internal fun tickingNowMs(every: Duration, enabled: Boolean = true): Long {
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(every, enabled) {
        if (!enabled) return@LaunchedEffect
        while (true) {
            delay(every)
            nowMs = System.currentTimeMillis()
        }
    }
    return nowMs
}
