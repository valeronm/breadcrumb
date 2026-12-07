package io.github.valeronm.breadcrumb.location

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.valeronm.breadcrumb.BuildConfig
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.util.DebugLog

/**
 * Hands the recorder an activity reading from an adb shell, as Play Services would report one, so a recording can be
 * opened and closed on an emulator, whose played routes fire no activity transitions. The reading goes through the
 * recorder's own rules: a STILL while the route still moves is held by the movement witness like any other.
 *
 * Registered only by the debug and perf manifests, behind `android.permission.DUMP`, which a shell holds and an app
 * cannot:
 * `adb shell am broadcast -n <applicationId>/io.github.valeronm.breadcrumb.location.DebugReadingReceiver --es activity WALKING`
 */
class DebugReadingReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (!BuildConfig.DEBUG_SETTINGS) return
        val name = intent.getStringExtra(EXTRA_ACTIVITY)
        val activity = ActivityType.entries.firstOrNull { it.name == name }
        val service = LocationRecordingService.instance
        when {
            activity == null -> DebugLog.w(TAG, "debug reading \"$name\" ignored — not one of ${ActivityType.entries}")

            service == null -> DebugLog.w(TAG, "debug reading $activity dropped — recorder not armed")

            else -> {
                DebugLog.i(TAG, "debug reading $activity")
                val pending = goAsync()
                service.onActivityChanged(activity, System.currentTimeMillis()) { pending.finish() }
            }
        }
    }

    private companion object {
        const val TAG = "DebugReading"
        const val EXTRA_ACTIVITY = "activity"
    }
}
