package io.github.valeronm.breadcrumb.ui.timeline

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import java.time.LocalDate

/**
 * The one day the Timeline's list, its map view and the Map tab are read on. A map moves [day]
 * itself. The list is asked for its day only as it is left, through [list], so scrolling it
 * writes nothing. The list returned to acts only if a map moved the day while it was away: a look
 * at a map and back keeps the list's reading position.
 */
internal class SharedDay(day: LocalDate, listDay: LocalDate = day) {
    var day by mutableStateOf(day)

    private var listSeenDay = listDay

    /** The list's reader, answering only while the list shows. */
    val list = TimelineViewedDay()

    /** Called before the list gives way to its map, while it can still be read. */
    fun leaveList() {
        list.read()?.let {
            day = it
            listSeenDay = it
        }
    }

    /** The day the list should scroll to as it shows again, if a map moved the day while it was away. */
    fun returnToList(): LocalDate? = day.takeIf { it != listSeenDay }.also { listSeenDay = day }

    companion object {
        val Saver = listSaver<SharedDay, String>(
            save = { listOf(it.day.toString(), it.listSeenDay.toString()) },
            restore = { SharedDay(LocalDate.parse(it[0]), LocalDate.parse(it[1])) },
        )
    }
}
