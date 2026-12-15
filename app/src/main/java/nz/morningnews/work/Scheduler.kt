package nz.morningnews.work

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

/**
 * Sets up background fetching:
 * - every 4 hours while online and the battery isn't low (WorkManager);
 * - each morning before the wake-up time, via one alarm that's allowed to
 *   fire in Doze ([AlarmManager.setAndAllowWhileIdle], no special permission).
 *   The alarm only starts a short expedited job; nothing keeps running.
 */
object Scheduler {

    private const val PERIODIC = "periodic-refresh"
    private const val MORNING = "morning-refresh"

    fun schedulePeriodic(context: Context) {
        val request = PeriodicWorkRequestBuilder<RefreshWorker>(4, TimeUnit.HOURS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .setRequiresBatteryNotLow(true)
                    .build(),
            )
            .build()
        // KEEP: this runs on every app start, and re-registering the job
        // would restart its 4-hour countdown each time.
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** Sets (or moves) the one morning alarm. Returns when it will go off. */
    fun armMorningAlarm(context: Context, wakeMinutes: Int, now: Long = System.currentTimeMillis()): Long {
        val at = MorningTime.next(now, wakeMinutes)
        context.getSystemService(AlarmManager::class.java)
            .setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarmIntent(context))
        return at
    }

    /** Called by the alarm: fetch now, as an expedited job that waits for a connection if needed. */
    fun runMorningRefresh(context: Context) {
        val request = OneTimeWorkRequestBuilder<RefreshWorker>()
            .setInputData(workDataOf(RefreshWorker.KEY_MORNING to true))
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.LINEAR, 5, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(MORNING, ExistingWorkPolicy.REPLACE, request)
    }

    private fun alarmIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, MorningAlarmReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
}
