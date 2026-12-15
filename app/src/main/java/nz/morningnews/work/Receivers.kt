package nz.morningnews.work

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import nz.morningnews.Services

/** The morning alarm: starts the fetch, then sets tomorrow's alarm. */
class MorningAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Scheduler.runMorningRefresh(context)
        val pending = goAsync()
        Services.get(context).scheduleAll { pending.finish() }
    }
}

/**
 * Alarms are wiped when the phone restarts, and a clock or time-zone change
 * moves when "6:20am" is, so all of these set the schedule up again.
 */
class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            -> {
                val pending = goAsync()
                Services.get(context).scheduleAll { pending.finish() }
            }
        }
    }
}
