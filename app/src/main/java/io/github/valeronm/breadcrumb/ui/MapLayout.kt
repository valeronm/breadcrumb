package io.github.valeronm.breadcrumb.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.valeronm.breadcrumb.data.Settings

/** The trial layout: one map in place of the Record and Timeline tabs. */
internal object MapLayout {

    var enabled by mutableStateOf(false)
        private set

    fun load(context: Context) {
        enabled = Settings.mapLayout(context)
    }

    fun setEnabled(context: Context, value: Boolean) {
        Settings.setMapLayout(context, value)
        load(context)
    }
}
