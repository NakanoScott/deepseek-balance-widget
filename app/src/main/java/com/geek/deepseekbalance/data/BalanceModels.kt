package com.geek.deepseekbalance.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class RefreshInterval(
    val id: String,
    val millis: Long,
    val shortLabel: String,
    val description: String
) {
    MANUAL("manual", 0L, "仅手动", "仅在点击刷新按钮时请求"),
    EVERY_2_HOURS("2h", 2L * 60 * 60 * 1000L, "2 小时", "低频自动同步（每 2 小时）"),
    EVERY_6_HOURS("6h", 6L * 60 * 60 * 1000L, "6 小时", "超低频自动同步（每 6 小时）"),
    EVERY_12_HOURS("12h", 12L * 60 * 60 * 1000L, "12 小时", "极低频自动同步（每 12 小时）");

    companion object {
        fun fromId(id: String?): RefreshInterval =
            entries.firstOrNull { it.id == id } ?: EVERY_2_HOURS
    }
}

enum class WidgetTheme(val id: String, val label: String) {
    OBSIDIAN("obsidian", "曜石黑"),
    OLED("oled", "纯黑 OLED"),
    FROSTED("frosted", "半透磨砂"),
    LIGHT("light", "极简浅色");

    companion object {
        fun fromId(id: String?): WidgetTheme =
            entries.firstOrNull { it.id == id } ?: OBSIDIAN
    }
}

enum class WidgetFooterMode(val id: String, val label: String) {
    TODAY_TOKENS("tokens", "今日 Token"),
    UPDATED_TIME("time", "同步时间"),
    TODAY_SPEND("today", "今日消耗"),
    ESTIMATED_DAYS("days", "预计可用");

    companion object {
        fun fromId(id: String?): WidgetFooterMode =
            entries.firstOrNull { it.id == id } ?: TODAY_TOKENS
    }
}

enum class QuietHoursPreset(
    val id: String,
    val label: String,
    val startHour: Int,
    val endHour: Int
) {
    OFF("off", "关闭", -1, -1),
    H23_07("23_07", "23:00–07:00", 23, 7),
    H00_08("00_08", "00:00–08:00", 0, 8),
    H01_09("01_09", "01:00–09:00", 1, 9);

    fun isQuietNow(nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (this == OFF) return false
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        return if (startHour < endHour) {
            hour in startHour until endHour
        } else {
            hour >= startHour || hour < endHour
        }
    }

    companion object {
        fun fromId(id: String?): QuietHoursPreset =
            entries.firstOrNull { it.id == id } ?: H00_08
    }
}

enum class WidgetSizeType(val id: String, val label: String) {
    SQUARE_2X2("2x2", "2×2 方形"),
    COMPACT_4X1("4x1", "4×1 横排"),
    DASHBOARD_4X2("4x2", "4×2 宽卡");

    companion object {
        fun fromId(id: String?): WidgetSizeType =
            entries.firstOrNull { it.id == id } ?: SQUARE_2X2
    }
}

data class DailySpendPoint(
    val dateKey: String,
    val label: String,
    val spent: Double,
    val tokens: Long = 0L,
    val requests: Long = 0L,
    val isToday: Boolean
)

data class CapturedConsoleEndpoint(
    val method: String = "GET",
    val url: String,
    val body: String? = null
)

data class ConsoleUsageSnapshot(
    val synced: Boolean = false,
    val sessionExpired: Boolean = false,
    val syncedAtMillis: Long = 0L,
    val lastAutoSyncAtMillis: Long = 0L,
    val lastAutoSyncNote: String? = null,
    val capturedEndpointCount: Int = 0,
    val cumulativeSpend: Double? = null,
    val period30dSpend: Double? = null,
    val period30dRequests: Long? = null,
    val period30dTokens: Long? = null,
    val todaySpend: Double? = null,
    val todayRequests: Long? = null,
    val todayTokens: Long? = null,
    val dailyMap: Map<String, DailyConsoleRecord> = emptyMap()
)

data class DailyConsoleRecord(
    val spent: Double? = null,
    val tokens: Long? = null,
    val requests: Long? = null
)

data class SpendAnalytics(
    val fromConsole: Boolean = false,
    val consoleExpired: Boolean = false,
    val lastAutoSyncAtMillis: Long = 0L,
    val lastAutoSyncNote: String? = null,
    val capturedEndpointCount: Int = 0,
    val todaySpend: Double = 0.0,
    val todayTokens: Long? = null,
    val todayRequests: Long? = null,
    val period30dSpend: Double? = null,
    val period30dTokens: Long? = null,
    val period30dRequests: Long? = null,
    val cumulativeSpend: Double? = null,
    val avgDailySpend7d: Double = 0.0,
    val totalSpend7d: Double = 0.0,
    val estimatedDaysLeft: Int? = null,
    val points7d: List<DailySpendPoint> = emptyList(),
    val sampleCount: Int = 0
)

data class AppSettings(
    val refreshInterval: RefreshInterval = RefreshInterval.EVERY_2_HOURS,
    val theme: WidgetTheme = WidgetTheme.OBSIDIAN,
    val showBorder: Boolean = true,
    val footerMode: WidgetFooterMode = WidgetFooterMode.TODAY_TOKENS,
    val alertThreshold: Double = 10.0,
    val alertNotifyEnabled: Boolean = true,
    val quietHours: QuietHoursPreset = QuietHoursPreset.H00_08
)

data class BalanceSnapshot(
    val hasKey: Boolean = false,
    val hasData: Boolean = false,
    val isAvailable: Boolean = false,
    val currency: String = "CNY",
    val totalBalance: String = "0.00",
    val grantedBalance: String = "0.00",
    val toppedUpBalance: String = "0.00",
    val updatedAtMillis: Long = 0L,
    val lastError: String? = null,
    val isSyncing: Boolean = false
) {
    fun totalAmountOrNull(): Double? = totalBalance.toDoubleOrNull()

    fun isLowBalance(threshold: Double): Boolean {
        if (!hasData || threshold <= 0.0) return false
        val current = totalAmountOrNull() ?: return false
        return current < threshold
    }

    fun isCriticalBalance(threshold: Double): Boolean {
        if (!hasData) return false
        if (!isAvailable) return true
        if (threshold <= 0.0) return false
        val current = totalAmountOrNull() ?: return false
        return current < (threshold * 0.4)
    }

    fun currencySymbol(): String = when (currency.uppercase(Locale.US)) {
        "CNY", "RMB" -> "¥"
        "USD" -> "$"
        "EUR" -> "€"
        else -> "$currency "
    }

    fun formattedBalance(): String {
        if (!hasKey || !hasData) return "--.--"
        return formatDecimal(totalBalance)
    }

    fun formattedTime(): String {
        if (updatedAtMillis <= 0L) return "--:--"
        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        return fmt.format(Date(updatedAtMillis))
    }

    fun hasGrantedAmount(): Boolean {
        val value = grantedBalance.toDoubleOrNull() ?: return false
        return value > 0.0001
    }

    fun compactFooter(settings: AppSettings, analytics: SpendAnalytics): String {
        if (isSyncing) return "同步中…"
        if (!hasKey && !analytics.fromConsole) return "点击配置 API Key"
        if (lastError != null && !hasData) return lastError
        if (!hasData) return "点击右上角刷新"
        val sym = currencySymbol()
        if (isLowBalance(settings.alertThreshold)) {
            return "低余额预警 · ${formattedTime()}"
        }
        return when (settings.footerMode) {
            WidgetFooterMode.TODAY_TOKENS -> {
                val tok = analytics.todayTokens
                val tok30 = analytics.period30dTokens
                when {
                    tok != null -> "今日 ${formatTokensRough(tok)}"
                    tok30 != null -> "30日 ${formatTokensRough(tok30)}"
                    else -> "更新 ${formattedTime()}"
                }
            }
            WidgetFooterMode.TODAY_SPEND -> {
                if (analytics.todaySpend > 0.004) {
                    "今日 -$sym${formatDecimal(analytics.todaySpend)}"
                } else {
                    "今日 ${sym}0.00 · ${formattedTime()}"
                }
            }
            WidgetFooterMode.ESTIMATED_DAYS -> {
                val days = analytics.estimatedDaysLeft
                if (days != null) {
                    if (days > 999) ">999 天 · ${formattedTime()}" else "约 $days 天 · ${formattedTime()}"
                } else {
                    "更新 ${formattedTime()}"
                }
            }
            WidgetFooterMode.UPDATED_TIME -> {
                if (hasGrantedAmount()) {
                    "赠 $sym${formatDecimal(grantedBalance)} · ${formattedTime()}"
                } else {
                    "更新 ${formattedTime()}"
                }
            }
        }
    }

    fun breakdownLine(): String {
        if (!hasKey) return "轻触配置 API Key"
        if (lastError != null && !hasData) return lastError
        if (!hasData) return "点击右侧按钮立即刷新"
        val sym = currencySymbol()
        return if (hasGrantedAmount()) {
            "充值 $sym${formatDecimal(toppedUpBalance)}  ·  赠送 $sym${formatDecimal(grantedBalance)}"
        } else {
            val state = if (isAvailable) "API READY" else "INSUFFICIENT"
            "$state  ·  ${currency.uppercase(Locale.US)}"
        }
    }

    companion object {
        const val TOP_UP_URL = "https://platform.deepseek.com/top_up"
        const val USAGE_URL = "https://platform.deepseek.com/usage"

        fun formatDecimal(raw: String): String {
            val num = raw.toDoubleOrNull() ?: return raw
            return String.format(Locale.US, "%.2f", num)
        }

        fun formatDecimal(value: Double): String = String.format(Locale.US, "%.2f", value)

        fun formatTokensRough(tokens: Long): String {
            val abs = kotlin.math.abs(tokens)
            return when {
                abs >= 1_000_000_000L -> String.format(Locale.US, "%.2fB", tokens / 1_000_000_000.0)
                abs >= 1_000_000L -> String.format(Locale.US, "%.2fM", tokens / 1_000_000.0)
                abs >= 1_000L -> String.format(Locale.US, "%.2fK", tokens / 1_000.0)
                else -> tokens.toString()
            }
        }

        fun formatTokens(tokens: Long): String {
            val abs = kotlin.math.abs(tokens)
            return when {
                abs >= 1_000_000_000L -> String.format(Locale.US, "%.2fB", tokens / 1_000_000_000.0)
                abs >= 100_000_000L -> String.format(Locale.US, "%.1fM", tokens / 1_000_000.0)
                abs >= 1_000_000L -> String.format(Locale.US, "%.2fM", tokens / 1_000_000.0)
                abs >= 10_000L -> String.format(Locale.US, "%.1fK", tokens / 1_000.0)
                abs >= 1_000L -> String.format(Locale.US, "%.2fK", tokens / 1_000.0)
                else -> tokens.toString()
            }
        }

        fun formatCount(count: Long): String {
            return when {
                count >= 1_000_000L -> String.format(Locale.US, "%.1fM", count / 1_000_000.0)
                count >= 10_000L -> String.format(Locale.US, "%.1fK", count / 1_000.0)
                else -> count.toString()
            }
        }
    }
}
