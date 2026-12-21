package com.example.feature

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

enum class RuntimePermissionStatus {
    GRANTED,
    NOT_REQUESTED,
    DENIED_CAN_RETRY,
    PERMANENTLY_DENIED,
    NOT_REQUIRED_ON_API,
}

object RuntimePermissionEvaluator {
    fun evaluate(
        isGranted: Boolean,
        wasRequestedBefore: Boolean,
        shouldShowRationale: Boolean,
        requiresRuntimeOnApi: Boolean = true,
    ): RuntimePermissionStatus {
        if (!requiresRuntimeOnApi) return RuntimePermissionStatus.NOT_REQUIRED_ON_API
        if (isGranted) return RuntimePermissionStatus.GRANTED
        if (!wasRequestedBefore) return RuntimePermissionStatus.NOT_REQUESTED
        return if (shouldShowRationale) {
            RuntimePermissionStatus.DENIED_CAN_RETRY
        } else {
            RuntimePermissionStatus.PERMANENTLY_DENIED
        }
    }

    fun evaluateForContext(context: Context, permission: String, apiInt: Int = Build.VERSION.SDK_INT): RuntimePermissionStatus {
        val requiredOnApi = when (permission) {
            Manifest.permission.POST_NOTIFICATIONS -> apiInt >= Build.VERSION_CODES.TIRAMISU
            else -> apiInt >= Build.VERSION_CODES.M
        }
        val granted = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        val prefs = PermissionPreferenceStore(context)
        val askedBefore = prefs.wasPermissionRequested(permission)
        val activity = findActivity(context)
        val showRationale = activity?.let {
            ActivityCompat.shouldShowRequestPermissionRationale(it, permission)
        } ?: false
        return evaluate(
            isGranted = granted,
            wasRequestedBefore = askedBefore,
            shouldShowRationale = showRationale,
            requiresRuntimeOnApi = requiredOnApi,
        )
    }

    tailrec fun findActivity(context: Context?): Activity? = when (context) {
        is Activity -> context
        is ContextWrapper -> findActivity(context.baseContext)
        else -> null
    }

    fun openAppPermissionSettings(context: Context): Boolean {
        return runCatching {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null),
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.isSuccess
    }
}

class PermissionPreferenceStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("neuron_permission_prefs", Context.MODE_PRIVATE)

    fun wasPermissionRequested(permission: String): Boolean =
        prefs.getBoolean("asked_$permission", false)

    fun markPermissionRequested(permission: String) {
        prefs.edit().putBoolean("asked_$permission", true).apply()
    }

    fun isWorkflowNotificationsEnabled(): Boolean =
        prefs.getBoolean("workflow_notifications_enabled", false)

    fun setWorkflowNotificationsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("workflow_notifications_enabled", enabled).apply()
    }
}
