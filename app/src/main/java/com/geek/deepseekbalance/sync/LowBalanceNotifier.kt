package com.geek.deepseekbalance.sync

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.geek.deepseekbalance.R
import com.geek.deepseekbalance.data.BalanceSnapshot
import com.geek.deepseekbalance.data.SecureStorage
import com.geek.deepseekbalance.ui.MainActivity

object LowBalanceNotifier {

    private const val CHANNEL_ID = "low_balance_alert"
    private const val NOTIFICATION_ID = 7001

    fun evaluate(context: Context, snapshot: BalanceSnapshot, storage: SecureStorage) {
        if (!snapshot.hasData) return
        val settings = storage.loadSettings()
        val threshold = settings.alertThreshold
        if (threshold <= 0.0) {
            storage.setLowAlertNotified(false)
            return
        }

        val current = snapshot.totalAmountOrNull() ?: return
        if (current >= threshold) {
            // Balance recovered (e.g. topped up); reset latch so next drop alerts cleanly
            if (storage.isLowAlertNotified()) {
                storage.setLowAlertNotified(false)
            }
            return
        }

        if (!settings.alertNotifyEnabled) return
        if (storage.isLowAlertNotified()) return

        if (sendNotification(context, snapshot, threshold)) {
            storage.setLowAlertNotified(true)
        }
    }

    private fun sendNotification(context: Context, snapshot: BalanceSnapshot, threshold: Double): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return false

        val channel = NotificationChannel(
            CHANNEL_ID,
            "低余额预警",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "当 DeepSeek API 余额低于设定阈值时推送一次提醒"
        }
        manager.createNotificationChannel(channel)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openAppPending = PendingIntent.getActivity(
            context,
            2001,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val topUpIntent = Intent(Intent.ACTION_VIEW, Uri.parse(BalanceSnapshot.TOP_UP_URL)).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        val topUpPending = PendingIntent.getActivity(
            context,
            2002,
            topUpIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val sym = snapshot.currencySymbol()
        val title = "DeepSeek 余额低于 $sym${BalanceSnapshot.formatDecimal(threshold)}"
        val text = "当前剩余 $sym${snapshot.formattedBalance()}，轻触前往开放平台充值"

        val topUpAction = Notification.Action.Builder(
            null,
            "前往充值",
            topUpPending
        ).build()

        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notify_alert)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openAppPending)
            .addAction(topUpAction)
            .setAutoCancel(true)
            .build()

        manager.notify(NOTIFICATION_ID, notification)
        return true
    }
}
