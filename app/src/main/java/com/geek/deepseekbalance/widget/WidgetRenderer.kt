package com.geek.deepseekbalance.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.RemoteViews
import com.geek.deepseekbalance.R
import com.geek.deepseekbalance.data.AppSettings
import com.geek.deepseekbalance.data.BalanceRepository
import com.geek.deepseekbalance.data.BalanceSnapshot
import com.geek.deepseekbalance.data.SecureStorage
import com.geek.deepseekbalance.data.SpendAnalytics
import com.geek.deepseekbalance.data.WidgetSizeType
import com.geek.deepseekbalance.data.WidgetTheme
import com.geek.deepseekbalance.ui.MainActivity

data class ThemeStyle(
    val cardBgRes: Int,
    val btnBgRes: Int,
    val refreshIconRes: Int,
    val topUpIconRes: Int,
    val primaryTextColor: Int,
    val secondaryTextColor: Int,
    val mutedTextColor: Int,
    val symbolTextColor: Int,
    val warnTextColor: Int,
    val dividerColor: Int
)

object WidgetRenderer {

    const val ACTION_MANUAL_REFRESH = "com.geek.deepseekbalance.ACTION_MANUAL_REFRESH"

    fun resolveThemeStyle(context: Context, theme: WidgetTheme, showBorder: Boolean): ThemeStyle {
        val cardBg = when (theme) {
            WidgetTheme.OBSIDIAN -> if (showBorder) R.drawable.bg_card_obsidian_border else R.drawable.bg_card_obsidian_noborder
            WidgetTheme.OLED -> if (showBorder) R.drawable.bg_card_oled_border else R.drawable.bg_card_oled_noborder
            WidgetTheme.FROSTED -> if (showBorder) R.drawable.bg_card_frosted_border else R.drawable.bg_card_frosted_noborder
            WidgetTheme.LIGHT -> if (showBorder) R.drawable.bg_card_light_border else R.drawable.bg_card_light_noborder
        }

        val btnBg = when (theme) {
            WidgetTheme.LIGHT -> R.drawable.bg_widget_btn_light
            WidgetTheme.FROSTED -> R.drawable.bg_widget_btn_frosted
            else -> R.drawable.bg_widget_btn_dark
        }

        val isLight = theme == WidgetTheme.LIGHT
        val divider = when (theme) {
            WidgetTheme.LIGHT -> context.getColor(R.color.light_divider)
            WidgetTheme.FROSTED -> context.getColor(R.color.frosted_divider)
            else -> context.getColor(R.color.dark_divider)
        }

        return ThemeStyle(
            cardBgRes = cardBg,
            btnBgRes = btnBg,
            refreshIconRes = if (isLight) R.drawable.ic_refresh_light else R.drawable.ic_refresh,
            topUpIconRes = if (isLight) R.drawable.ic_topup_light else R.drawable.ic_topup_dark,
            primaryTextColor = context.getColor(if (isLight) R.color.light_text_primary else R.color.text_primary),
            secondaryTextColor = context.getColor(if (isLight) R.color.light_text_secondary else R.color.text_secondary),
            mutedTextColor = context.getColor(if (isLight) R.color.light_text_muted else R.color.text_muted),
            symbolTextColor = context.getColor(if (isLight) R.color.light_text_symbol else R.color.text_symbol),
            warnTextColor = context.getColor(if (isLight) R.color.status_warn_text_light else R.color.status_warn_text_dark),
            dividerColor = divider
        )
    }

    fun statusDotRes(snapshot: BalanceSnapshot, settings: AppSettings): Int = when {
        snapshot.isSyncing -> R.drawable.dot_status_sync
        !snapshot.hasKey -> R.drawable.dot_status_idle
        snapshot.lastError != null -> R.drawable.dot_status_err
        snapshot.hasData && snapshot.isCriticalBalance(settings.alertThreshold) -> R.drawable.dot_status_err
        snapshot.hasData && snapshot.isLowBalance(settings.alertThreshold) -> R.drawable.dot_status_warn
        snapshot.hasData && snapshot.isAvailable -> R.drawable.dot_status_ok
        else -> R.drawable.dot_status_idle
    }

    fun balanceTextColor(context: Context, snapshot: BalanceSnapshot, settings: AppSettings, style: ThemeStyle): Int {
        return when {
            snapshot.hasData && snapshot.isCriticalBalance(settings.alertThreshold) -> context.getColor(R.color.status_err)
            snapshot.hasData && snapshot.isLowBalance(settings.alertThreshold) -> style.warnTextColor
            else -> style.primaryTextColor
        }
    }

    fun hasAnyActiveWidget(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context.applicationContext)
        return allProviders(context.applicationContext).any { manager.getAppWidgetIds(it).isNotEmpty() }
    }

    fun renderAll(
        context: Context,
        snapshot: BalanceSnapshot = BalanceRepository.currentSnapshot(context)
    ) {
        val appContext = context.applicationContext
        val manager = AppWidgetManager.getInstance(appContext)
        val settings = SecureStorage(appContext).loadSettings()
        val analytics = BalanceRepository.currentAnalytics(appContext)

        renderProvider(appContext, manager, DeepSeekWidgetProvider::class.java, WidgetSizeType.SQUARE_2X2, snapshot, settings, analytics)
        renderProvider(appContext, manager, DeepSeekWidgetCompactProvider::class.java, WidgetSizeType.COMPACT_4X1, snapshot, settings, analytics)
        renderProvider(appContext, manager, DeepSeekWidgetDashboardProvider::class.java, WidgetSizeType.DASHBOARD_4X2, snapshot, settings, analytics)
    }

    fun renderSingleProvider(
        context: Context,
        manager: AppWidgetManager,
        widgetIds: IntArray,
        providerClass: Class<*>,
        sizeType: WidgetSizeType,
        snapshot: BalanceSnapshot
    ) {
        val appContext = context.applicationContext
        val settings = SecureStorage(appContext).loadSettings()
        val analytics = BalanceRepository.currentAnalytics(appContext)
        val views = buildViews(appContext, providerClass, sizeType, snapshot, settings, analytics)
        for (id in widgetIds) {
            manager.updateAppWidget(id, views)
        }
    }

    private fun renderProvider(
        context: Context,
        manager: AppWidgetManager,
        providerClass: Class<*>,
        sizeType: WidgetSizeType,
        snapshot: BalanceSnapshot,
        settings: AppSettings,
        analytics: SpendAnalytics
    ) {
        val ids = manager.getAppWidgetIds(ComponentName(context, providerClass))
        if (ids.isEmpty()) return
        val views = buildViews(context, providerClass, sizeType, snapshot, settings, analytics)
        for (id in ids) {
            manager.updateAppWidget(id, views)
        }
    }

    private fun buildViews(
        context: Context,
        providerClass: Class<*>,
        sizeType: WidgetSizeType,
        snapshot: BalanceSnapshot,
        settings: AppSettings,
        analytics: SpendAnalytics
    ): RemoteViews {
        val layoutRes = when (sizeType) {
            WidgetSizeType.SQUARE_2X2 -> R.layout.widget_deepseek_balance
            WidgetSizeType.COMPACT_4X1 -> R.layout.widget_deepseek_4x1
            WidgetSizeType.DASHBOARD_4X2 -> R.layout.widget_deepseek_4x2
        }
        val views = RemoteViews(context.packageName, layoutRes)
        val style = resolveThemeStyle(context, settings.theme, settings.showBorder)

        views.setInt(R.id.widget_root, "setBackgroundResource", style.cardBgRes)
        views.setImageViewResource(R.id.widget_status_dot, statusDotRes(snapshot, settings))
        views.setTextColor(R.id.widget_brand, style.secondaryTextColor)

        views.setTextViewText(R.id.widget_currency, snapshot.currencySymbol())
        views.setTextColor(R.id.widget_currency, style.symbolTextColor)

        views.setTextViewText(R.id.widget_balance, snapshot.formattedBalance())
        views.setTextColor(R.id.widget_balance, balanceTextColor(context, snapshot, settings, style))

        views.setInt(R.id.widget_refresh_btn, "setBackgroundResource", style.btnBgRes)
        views.setImageViewResource(
            R.id.widget_refresh_btn,
            if (snapshot.isSyncing) R.drawable.ic_refresh_active else style.refreshIconRes
        )

        val footerColor = when {
            snapshot.isSyncing -> context.getColor(R.color.accent_blue)
            snapshot.lastError != null -> context.getColor(R.color.status_err)
            snapshot.hasData && snapshot.isLowBalance(settings.alertThreshold) -> style.warnTextColor
            else -> style.secondaryTextColor
        }

        when (sizeType) {
            WidgetSizeType.SQUARE_2X2 -> {
                val sparkBitmap = WidgetSparklineRenderer.renderTokenBars(analytics, settings.theme, 420, 96)
                views.setImageViewBitmap(R.id.widget_sparkline, sparkBitmap)
                views.setTextViewText(R.id.widget_subtext, snapshot.compactFooter(settings, analytics))
                views.setTextColor(R.id.widget_subtext, footerColor)
            }
            WidgetSizeType.COMPACT_4X1 -> {
                val sparkBitmap = WidgetSparklineRenderer.renderTokenBars(analytics, settings.theme, 246, 72)
                views.setImageViewBitmap(R.id.widget_sparkline, sparkBitmap)

                val metaText = when {
                    snapshot.isSyncing -> "· 同步中"
                    snapshot.lastError != null -> "· 异常"
                    snapshot.hasData -> "· ${snapshot.formattedTime()}"
                    else -> "· 待配置"
                }
                views.setTextViewText(R.id.widget_subtext, metaText)
                views.setTextColor(
                    R.id.widget_subtext,
                    if (snapshot.isSyncing) context.getColor(R.color.accent_blue) else style.mutedTextColor
                )

                val roughTokenText = when {
                    analytics.todayTokens != null -> "今日 ${BalanceSnapshot.formatTokensRough(analytics.todayTokens)}"
                    analytics.period30dTokens != null -> "30日 ${BalanceSnapshot.formatTokensRough(analytics.period30dTokens)}"
                    else -> "今日 --"
                }
                views.setTextViewText(R.id.widget_today_token_label, roughTokenText)
                views.setTextColor(
                    R.id.widget_today_token_label,
                    if ((analytics.todayTokens ?: 0L) > 0L) context.getColor(R.color.accent_blue) else style.secondaryTextColor
                )
            }
            WidgetSizeType.DASHBOARD_4X2 -> {
                val sparkBitmap = WidgetSparklineRenderer.renderTokenBars(analytics, settings.theme, 348, 102)
                views.setImageViewBitmap(R.id.widget_sparkline, sparkBitmap)

                val timeMeta = when {
                    snapshot.isSyncing -> "· 同步中"
                    !snapshot.hasKey -> "· 待配置"
                    snapshot.lastError != null -> "· 异常"
                    snapshot.hasData -> "· ${snapshot.formattedTime()}"
                    else -> "· 待刷新"
                }
                views.setTextViewText(R.id.widget_time_meta, timeMeta)
                views.setTextColor(
                    R.id.widget_time_meta,
                    if (snapshot.isSyncing) context.getColor(R.color.accent_blue) else style.mutedTextColor
                )

                val sym = snapshot.currencySymbol()
                val primaryMetric = when {
                    analytics.todayTokens != null -> "今日 ${BalanceSnapshot.formatTokensRough(analytics.todayTokens)}"
                    analytics.period30dTokens != null -> "30日 ${BalanceSnapshot.formatTokensRough(analytics.period30dTokens)}"
                    else -> "今日 --"
                }
                val secondaryMetric = when {
                    analytics.todaySpend > 0.004 ->
                        "今日 -$sym${BalanceSnapshot.formatDecimal(analytics.todaySpend)}"
                    analytics.todayRequests != null ->
                        "今日 ${BalanceSnapshot.formatCount(analytics.todayRequests)} 次"
                    analytics.estimatedDaysLeft != null -> {
                        val d = analytics.estimatedDaysLeft
                        if (d > 999) "预计 >999 天" else "预计 $d 天"
                    }
                    else -> "今日 ${sym}0.00"
                }
                views.setTextViewText(R.id.widget_metric_primary, primaryMetric)
                views.setTextColor(
                    R.id.widget_metric_primary,
                    if ((analytics.todayTokens ?: 0L) > 0L) context.getColor(R.color.accent_blue) else style.secondaryTextColor
                )
                views.setTextViewText(R.id.widget_metric_secondary, secondaryMetric)
                views.setTextColor(R.id.widget_metric_secondary, style.mutedTextColor)

                views.setInt(R.id.widget_divider, "setBackgroundColor", style.dividerColor)

                val footerLeft = when {
                    analytics.cumulativeSpend != null && analytics.period30dSpend != null ->
                        "累计 $sym${BalanceSnapshot.formatDecimal(analytics.cumulativeSpend)} · 30日 $sym${BalanceSnapshot.formatDecimal(analytics.period30dSpend)}"
                    analytics.cumulativeSpend != null ->
                        "累计消费 $sym${BalanceSnapshot.formatDecimal(analytics.cumulativeSpend)}"
                    else -> snapshot.breakdownLine()
                }
                views.setTextViewText(R.id.widget_subtext, footerLeft)
                views.setTextColor(
                    R.id.widget_subtext,
                    if (snapshot.lastError != null && !snapshot.hasData) context.getColor(R.color.status_err)
                    else style.mutedTextColor
                )

                val (tagText, tagColor) = when {
                    snapshot.isSyncing -> "SYNCING" to context.getColor(R.color.accent_blue)
                    !snapshot.hasKey -> "SETUP" to style.mutedTextColor
                    snapshot.lastError != null -> "ERR" to context.getColor(R.color.status_err)
                    snapshot.hasData && snapshot.isCriticalBalance(settings.alertThreshold) -> "CRITICAL" to context.getColor(R.color.status_err)
                    snapshot.hasData && snapshot.isLowBalance(settings.alertThreshold) -> "LOW" to style.warnTextColor
                    snapshot.hasData && snapshot.isAvailable -> "READY" to context.getColor(R.color.status_ok)
                    else -> "IDLE" to style.mutedTextColor
                }
                views.setTextViewText(R.id.widget_status_tag, tagText)
                views.setTextColor(R.id.widget_status_tag, tagColor)

                views.setInt(R.id.widget_topup_btn, "setBackgroundResource", style.btnBgRes)
                views.setImageViewResource(R.id.widget_topup_btn, style.topUpIconRes)

                val topUpIntent = Intent(Intent.ACTION_VIEW, Uri.parse(BalanceSnapshot.TOP_UP_URL)).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                val topUpPending = PendingIntent.getActivity(
                    context,
                    1003,
                    topUpIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widget_topup_btn, topUpPending)
            }
        }

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openAppPending = PendingIntent.getActivity(
            context,
            1001,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_root, openAppPending)

        val refreshIntent = Intent(context, providerClass).apply {
            action = ACTION_MANUAL_REFRESH
        }
        val refreshPending = PendingIntent.getBroadcast(
            context,
            1010 + sizeType.ordinal,
            refreshIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_refresh_btn, refreshPending)

        return views
    }

    private fun allProviders(context: Context): List<ComponentName> = listOf(
        ComponentName(context, DeepSeekWidgetProvider::class.java),
        ComponentName(context, DeepSeekWidgetCompactProvider::class.java),
        ComponentName(context, DeepSeekWidgetDashboardProvider::class.java)
    )
}
