package com.example.background

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.NeuronApplication
import com.example.R
import com.example.core.database.UserSettingEntity
import com.example.feature.AppLanguage
import com.example.feature.AppUpdateChecker
import com.example.feature.AppVersionMetadata
import com.example.feature.GitHubReleaseInfo
import com.example.feature.PermissionPreferenceStore
import com.example.feature.UpdateCheckState
import com.example.feature.UpdateThrottleTracker
import java.util.concurrent.TimeUnit

object AppUpdateNotifier {
    const val CHANNEL_ID = "neuron_app_updates"
    const val NOTIFICATION_ID = 1007
    const val ACTION_SHOW_UPDATE = "com.wannsensei.neuron.ACTION_SHOW_UPDATE"

    fun canPostUpdateNotification(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        }
        return runCatching { NotificationManagerCompat.from(context).areNotificationsEnabled() }.getOrDefault(true)
    }

    fun notifyUpdateAvailable(
        context: Context,
        release: GitHubReleaseInfo,
        isIndonesian: Boolean,
    ): Boolean {
        if (!canPostUpdateNotification(context)) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notif_channel_updates_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = context.getString(R.string.notif_channel_updates_desc)
            }
            nm.createNotificationChannel(channel)
        }

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_SHOW_UPDATE
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val snippet = release.notesPreview
            .lines()
            .map { it.trim().trimStart('#', '-', '*', ' ') }
            .firstOrNull { it.isNotBlank() }
            ?: if (isIndonesian) {
                "Ketuk untuk lihat catatan rilis dan pasang pembaruan."
            } else {
                "Tap to view release notes and install the update."
            }

        val title = if (isIndonesian) {
            "NEURON ${release.tagName} Tersedia"
        } else {
            "NEURON ${release.tagName} Available"
        }

        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shortcut_knowledge)
            .setContentTitle(title)
            .setContentText(snippet)
            .setStyle(NotificationCompat.BigTextStyle().bigText(snippet))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        return runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notif)
        }.isSuccess
    }
}

/**
 * Periodic background worker checking GitHub Releases for new NEURON versions and alerting users
 * via OS notifications when permitted. Respects LOCAL_ONLY privacy mode.
 */
class AppUpdateCheckWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? NeuronApplication ?: return Result.success()
        val systemDao = app.container.database.systemDao()
        val privacy = app.container.database.providerDao().getRoutingPolicy()?.privacyMode ?: "STANDARD"
        if (!UpdateThrottleTracker.shouldRunAutoCheck(privacy)) return Result.success()

        val nowMs = System.currentTimeMillis()
        systemDao.upsertSetting(UserSettingEntity(UpdateThrottleTracker.KEY_LAST_AUTO_CHECK_MS, nowMs.toString()))

        val result = AppUpdateChecker.checkLatestRelease(AppVersionMetadata.versionName)
        if (result is UpdateCheckState.UpdateAvailable) {
            val lastNotified = systemDao.getSetting(UpdateThrottleTracker.KEY_LAST_NOTIFIED_RELEASE_TAG)
            if (UpdateThrottleTracker.shouldSendUpdateNotification(lastNotified, result.release.tagName)) {
                val langCode = systemDao.getSetting(AppLanguage.SETTINGS_KEY)
                val isId = AppLanguage.fromCode(langCode).isIndonesianActive()
                val posted = AppUpdateNotifier.notifyUpdateAvailable(applicationContext, result.release, isId)
                if (posted) {
                    systemDao.upsertSetting(
                        UserSettingEntity(
                            UpdateThrottleTracker.KEY_LAST_NOTIFIED_RELEASE_TAG,
                            result.release.tagName,
                        ),
                    )
                }
            }
        }
        return Result.success()
    }
}

/**
 * WorkManager worker for deferrable scheduled or background workflow executions.
 * Respects Android OS battery/lifecycle limits without promising exact-time execution.
 */
class ScheduledWorkflowWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val workflowId = inputData.getString("workflowId") ?: return Result.failure()
        val app = applicationContext as? NeuronApplication ?: return Result.failure()
        val wf = app.container.database.toolWorkflowDao().getWorkflowById(workflowId) ?: return Result.success()
        if (!wf.isEnabled) return Result.success()
        val run = app.container.workflowExecutor.execute(wf, inputData.getString("inputText") ?: "Scheduled trigger run")
        if (run.status == "SUCCEEDED" || run.status == "WAITING_FOR_CONFIRMATION") {
            postCompletionNotificationIfPermitted(applicationContext, wf.name, run.status)
            return Result.success()
        }
        return if (runAttemptCount < wf.maxRetries) Result.retry() else Result.failure()
    }

    private fun postCompletionNotificationIfPermitted(
        context: Context,
        workflowName: String,
        status: String,
    ) {
        if (!PermissionPreferenceStore(context).isWorkflowNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notif_channel_workflow_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = context.getString(R.string.notif_channel_workflow_desc)
            }
            nm.createNotificationChannel(channel)
        }
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shortcut_knowledge)
            .setContentTitle(workflowName)
            .setContentText(context.getString(R.string.notif_workflow_finished, status))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(workflowName.hashCode(), notif)
        }
    }

    companion object {
        const val CHANNEL_ID = "neuron_workflow_alerts"
    }
}

object NeuronWorkScheduler {
    fun schedulePeriodicUpdateCheck(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val req = PeriodicWorkRequestBuilder<AppUpdateCheckWorker>(12L, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "neuron_periodic_app_update",
            ExistingPeriodicWorkPolicy.KEEP,
            req,
        )
    }

    fun scheduleWorkflow(context: Context, workflowId: String, intervalMinutes: Int) {
        val safeMinutes = intervalMinutes.coerceAtLeast(15).toLong()
        val req = PeriodicWorkRequestBuilder<ScheduledWorkflowWorker>(safeMinutes, TimeUnit.MINUTES)
            .setInputData(Data.Builder().putString("workflowId", workflowId).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "neuron_wf_$workflowId",
            ExistingPeriodicWorkPolicy.UPDATE,
            req,
        )
    }

    fun cancelWorkflow(context: Context, workflowId: String) {
        WorkManager.getInstance(context).cancelUniqueWork("neuron_wf_$workflowId")
    }

    fun runWorkflowOnce(context: Context, workflowId: String, inputText: String) {
        val req = OneTimeWorkRequestBuilder<ScheduledWorkflowWorker>()
            .setInputData(
                Data.Builder()
                    .putString("workflowId", workflowId)
                    .putString("inputText", inputText)
                    .build(),
            )
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "neuron_wf_once_$workflowId",
            ExistingWorkPolicy.REPLACE,
            req,
        )
    }
}
