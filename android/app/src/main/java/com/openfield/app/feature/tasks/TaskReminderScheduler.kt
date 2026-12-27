package com.openfield.app.feature.tasks

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.openfield.app.MainActivity
import com.openfield.app.R
import java.util.concurrent.TimeUnit

/**
 * 100% offline local due-date reminder scheduling using WorkManager.
 * No remote push servers or network access required.
 */
object TaskReminderScheduler {

    private const val CHANNEL_ID = "crux_task_reminders"
    private const val KEY_TASK_ID = "task_id"
    private const val KEY_TITLE = "task_title"

    private fun workName(taskId: String) = "crux_task_reminder_$taskId"

    fun scheduleReminder(context: Context, taskId: String, title: String, dueAtMillis: Long) {
        val delayMs = dueAtMillis - System.currentTimeMillis()
        if (delayMs <= 0L) {
            cancelReminder(context, taskId)
            return
        }
        val data = Data.Builder()
            .putString(KEY_TASK_ID, taskId)
            .putString(KEY_TITLE, title)
            .build()

        val request = OneTimeWorkRequestBuilder<TaskReminderWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setInputData(data)
            .build()

        WorkManager.getInstance(context)
            .enqueueUniqueWork(workName(taskId), ExistingWorkPolicy.REPLACE, request)
    }

    fun cancelReminder(context: Context, taskId: String) {
        WorkManager.getInstance(context).cancelUniqueWork(workName(taskId))
    }

    internal fun showNotification(context: Context, taskId: String, title: String) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val existing = nm.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        "Task Reminders",
                        NotificationManager.IMPORTANCE_DEFAULT
                    ).apply {
                        description = "Local due-date reminders for CRUX tasks"
                    }
                )
            }
        }
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            context,
            taskId.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Task Reminder")
            .setContentText(title)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        nm.notify(taskId.hashCode(), notification)
    }
}

class TaskReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val taskId = inputData.getString("task_id") ?: return Result.success()
        val title = inputData.getString("task_title") ?: "Scheduled task"
        TaskReminderScheduler.showNotification(applicationContext, taskId, title)
        return Result.success()
    }
}
