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
import nz.morningnews.data.Refresher

/**
 * Fetches new stories in the background. Runs every few hours, and once
 * each morning (started by [MorningAlarmReceiver]) as an expedited job.
 */
class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val refresher = Services.get(applicationContext).refresher
        val morning = inputData.getBoolean(KEY_MORNING, false)
        // The morning fetch skips the news only if it was fetched in the last 15 minutes
        // (say the regular fetch has just run), and the videos if they're under an hour old.
        // The regular one fetches news over an hour old, and videos only every 10 hours or so.
        val outcome = if (morning) {
            refresher.refreshIfStale(MORNING_FRESH_MS, videoMaxAgeMs = Refresher.STALE_AFTER_MS)
        } else {
            refresher.refreshIfStale(Refresher.STALE_AFTER_MS, videoMaxAgeMs = Refresher.BACKGROUND_VIDEOS_AFTER_MS)
        }
        Log.i(
            TAG,
            if (outcome == null) "${if (morning) "Morning" else "Background"} fetch skipped: stories and videos are recent"
            else "${if (morning) "Morning" else "Background"} fetch: ${outcome.updated.size} topics updated, ${outcome.failed.size} failed; " +
                "${outcome.videosUpdated.size} channels updated, ${outcome.videosFailed.size} failed",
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
        private const val MORNING_FRESH_MS = 15 * 60_000L
        const val TAG = "LatestNews"
        private const val MAX_RETRIES = 3
        private const val CHANNEL = "refresh"
        private const val NOTIFICATION_ID = 1
    }
}
