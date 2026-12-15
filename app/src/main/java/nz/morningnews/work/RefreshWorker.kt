package nz.morningnews.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import nz.morningnews.R
import nz.morningnews.Services

/**
 * Fetches new stories in the background. Runs every few hours, and once
 * each morning (started by [MorningAlarmReceiver]) as an expedited job.
 */
class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val refresher = Services.get(applicationContext).refresher
        val morning = inputData.getBoolean(KEY_MORNING, false)
        // The morning fetch always runs; the regular one skips if the app fetched recently.
        val outcome = if (morning) refresher.refresh() else refresher.refreshIfStale()
        Log.i(
            TAG,
            if (outcome == null) "Background fetch skipped: stories are recent"
            else "${if (morning) "Morning" else "Background"} fetch: ${outcome.updated.size} topics updated, ${outcome.failed.size} failed",
        )
        val nothingFetched = outcome?.allFailed == true
        // A failed morning fetch tries again a few times, 5, 10 and 15 minutes later.
        return if (morning && nothingFetched && runAttemptCount < MAX_RETRIES) Result.retry() else Result.success()
    }

    /** Only used on Android 11 and older, where an expedited job shows a quiet notification while it runs. */
    override suspend fun getForegroundInfo(): ForegroundInfo {
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Getting news", NotificationManager.IMPORTANCE_LOW),
            )
        }
        val n = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle("Getting the latest news")
            .setSilent(true)
            .build()
        return ForegroundInfo(NOTIFICATION_ID, n)
    }

    companion object {
        const val KEY_MORNING = "morning"
        const val TAG = "LatestNews"
        private const val MAX_RETRIES = 3
        private const val CHANNEL = "refresh"
        private const val NOTIFICATION_ID = 1
    }
}
