package dev.getmoist.unabridged.transfers

import android.app.*
import android.app.job.*
import android.content.Intent
import dev.getmoist.unabridged.MainActivity
import dev.getmoist.unabridged.library.*
import kotlinx.coroutines.*

class DownloadJob : JobService() {
    private val tasks = mutableMapOf<Int, Job>()

    private fun notification(a: Attempt?): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel("books", "Downloads", NotificationManager.IMPORTANCE_LOW)
        )
        return Notification.Builder(this, "books")
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Unabridged • ${a?.state?:"Starting"}")
            .setContentText("${a?.bytes?:0} bytes saved • ${a?.message.orEmpty()}")
            .setProgress(
                100,
                (((a?.bytes ?: 0) * 100) / (a?.total ?: 1).coerceAtLeast(1)).toInt(),
                a?.total == null,
            )
            .setOnlyAlertOnce(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, MainActivity::class.java).putExtra("downloads", true),
                    PendingIntent.FLAG_IMMUTABLE,
                )
            )
            .build()
    }

    override fun onStartJob(params: JobParameters): Boolean {
        val id = params.jobId
        setNotification(params, id, notification(null), JOB_END_NOTIFICATION_POLICY_REMOVE)
        tasks[id]?.cancel()
        tasks[id] =
            app.scope.launch {
                try {
                    val a = app.dao.byJob(id) ?: return@launch
                    app.transfers.execute(a, params.network) { next ->
                        setNotification(
                            params,
                            id,
                            notification(next),
                            JOB_END_NOTIFICATION_POLICY_REMOVE,
                        )
                    }
                } finally {
                    withContext(Dispatchers.Main) {
                        tasks.remove(id)
                        jobFinished(params, false)
                    }
                }
            }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        tasks.remove(params.jobId)?.cancel()
        val retry = params.stopReason == JobParameters.STOP_REASON_CONSTRAINT_CONNECTIVITY
        app.scope.launch { app.transfers.stopped(params.jobId, retry) }
        return retry
    }
}
