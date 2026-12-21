package com.example.background

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.NeuronApplication
import com.example.R
import com.example.feature.PermissionPreferenceStore
import java.util.concurrent.TimeUnit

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
