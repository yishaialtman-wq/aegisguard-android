package com.yishai.aegisguard

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat

/**
 * Android does not let an app block device-admin deactivation outright,
 * so this does the two things it can:
 *  - shows a clear warning on the deactivation screen, and
 *  - records + announces any deactivation as a tamper event, so turning
 *    protection off is never silent.
 * The accessibility guard blocks the Settings paths that reach this
 * screen while the wait is running.
 */
class GuardDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        val prefs = context.getSharedPreferences("aegis_prefs", Context.MODE_PRIVATE)
        prefs.edit().putLong("admin_disable_requested_ms",
            System.currentTimeMillis()).apply()
        return "Protection is still on. If you are trying to get around " +
            "the wait, stop, breathe, and go back. Deactivating will be " +
            "recorded and reported."
    }

    override fun onDisabled(context: Context, intent: Intent) {
        val prefs = context.getSharedPreferences("aegis_prefs", Context.MODE_PRIVATE)
        prefs.edit()
            .putLong("admin_disabled_ms", System.currentTimeMillis())
            .putBoolean("tamper_detected", true)
            .apply()
        notifyTamper(context)
    }

    override fun onEnabled(context: Context, intent: Intent) {
        val prefs = context.getSharedPreferences("aegis_prefs", Context.MODE_PRIVATE)
        prefs.edit().putBoolean("tamper_detected", false).apply()
    }

    private fun notifyTamper(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel("guard_alerts", "Guard alerts",
                NotificationManager.IMPORTANCE_HIGH))
        val notification = NotificationCompat.Builder(context, "guard_alerts")
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("Protection was turned off")
            .setContentText("Device admin was deactivated while protection was on.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        try { nm.notify(1001, notification) } catch (e: SecurityException) { }
    }
}
