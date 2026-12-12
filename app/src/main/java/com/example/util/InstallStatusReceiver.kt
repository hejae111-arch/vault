package com.example.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.content.IntentCompat

class InstallStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ApkInspectorAndInstaller.ACTION_INSTALL_STATUS) return
        val appId = intent.getStringExtra(ApkInspectorAndInstaller.EXTRA_INSTALL_APP_ID).orEmpty()
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -999)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val confirmIntent = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
            if (confirmIntent != null) {
                try {
                    confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(confirmIntent)
                } catch (e: Exception) {
                    ApkInspectorAndInstaller.emitInstallResult(
                        InstallResultEvent(
                            appId = appId,
                            status = PackageInstaller.STATUS_FAILURE,
                            message = e.localizedMessage ?: "Unable to launch system APK installer.",
                        )
                    )
                }
            }
        } else if (status != -999) {
            ApkInspectorAndInstaller.emitInstallResult(
                InstallResultEvent(
                    appId = appId,
                    status = status,
                    message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE),
                )
            )
        }
    }
}
