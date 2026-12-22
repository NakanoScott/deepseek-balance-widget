package com.geek.deepseekbalance.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import com.geek.deepseekbalance.data.BalanceRepository
import com.geek.deepseekbalance.data.WidgetSizeType
import com.geek.deepseekbalance.sync.RefreshScheduler
import com.geek.deepseekbalance.ui.MainActivity

abstract class BaseDeepSeekWidgetProvider : AppWidgetProvider() {

    protected abstract val sizeType: WidgetSizeType

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        RefreshScheduler.syncSchedule(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        if (!WidgetRenderer.hasAnyActiveWidget(context)) {
            RefreshScheduler.cancel(context)
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val snapshot = BalanceRepository.currentSnapshot(context)
        WidgetRenderer.renderSingleProvider(
            context = context,
            manager = appWidgetManager,
            widgetIds = appWidgetIds,
            providerClass = this::class.java,
            sizeType = sizeType,
            snapshot = snapshot
        )

        if (snapshot.hasKey && !snapshot.hasData) {
            val pendingResult = goAsync()
            BalanceRepository.refreshAsync(context, isManual = false) {
                pendingResult.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == WidgetRenderer.ACTION_MANUAL_REFRESH) {
            val snapshot = BalanceRepository.currentSnapshot(context)
            if (!snapshot.hasKey) {
                val launch = Intent(context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                context.startActivity(launch)
                return
            }
            val pendingResult = goAsync()
            BalanceRepository.refreshAsync(context, isManual = true) {
                pendingResult.finish()
            }
        }
    }
}
