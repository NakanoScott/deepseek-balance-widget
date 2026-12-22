package com.geek.deepseekbalance.data

import android.content.Context
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.floor

/**
 * Lightweight local spend history tracker.
 * Accumulates positive balance drops per calendar day so top-ups never produce negative spend.
 */
class BalanceHistoryStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun recordObservation(totalBalance: Double, currency: String, timestampMillis: Long = System.currentTimeMillis()) {
        val lastCurrency = prefs.getString(KEY_LAST_CURRENCY, null)
        val hasLast = prefs.contains(KEY_LAST_BALANCE)
        val lastBalance = prefs.getFloat(KEY_LAST_BALANCE, 0f).toDouble()

        val dailyMap = loadDailyMap()
        val todayKey = formatDateKey(timestampMillis)

        if (hasLast && (lastCurrency == null || lastCurrency.equals(currency, ignoreCase = true))) {
            val delta = lastBalance - totalBalance
            if (delta > 0.0001) {
                val prevSpent = dailyMap[todayKey] ?: 0.0
                dailyMap[todayKey] = prevSpent + delta
            }
        } else if (!dailyMap.containsKey(todayKey)) {
            dailyMap[todayKey] = 0.0
        }

        pruneOldDays(dailyMap, MAX_DAYS_RETAINED)
        val sampleCount = prefs.getInt(KEY_SAMPLE_COUNT, 0) + 1

        prefs.edit()
            .putFloat(KEY_LAST_BALANCE, totalBalance.toFloat())
            .putString(KEY_LAST_CURRENCY, currency)
            .putInt(KEY_SAMPLE_COUNT, sampleCount)
            .putString(KEY_DAILY_SPEND_JSON, encodeDailyMap(dailyMap))
            .apply()
    }

    @Synchronized
    fun clear() {
        prefs.edit().clear().apply()
    }

    @Synchronized
    fun computeAnalytics(currentBalance: Double?): SpendAnalytics {
        val dailyMap = loadDailyMap()
        val sampleCount = prefs.getInt(KEY_SAMPLE_COUNT, 0)

        val cal = Calendar.getInstance()
        val points = ArrayList<DailySpendPoint>(7)
        val todayKey = formatDateKey(cal.timeInMillis)

        // Build chronological 7-day window ending today
        cal.add(Calendar.DAY_OF_YEAR, -6)
        var total7d = 0.0
        var activeDays = 0

        for (i in 0 until 7) {
            val key = formatDateKey(cal.timeInMillis)
            val isToday = key == todayKey
            val spent = dailyMap[key] ?: 0.0
            total7d += spent
            if (dailyMap.containsKey(key) || spent > 0.0001) {
                activeDays++
            }
            val label = if (isToday) "今日" else formatShortLabel(cal.timeInMillis)
            points.add(DailySpendPoint(dateKey = key, label = label, spent = spent, isToday = isToday))
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }

        val todaySpend = dailyMap[todayKey] ?: 0.0
        val divisor = activeDays.coerceAtLeast(1)
        val avgDaily = total7d / divisor

        val estimatedDays = if (currentBalance != null && currentBalance >= 0.0 && avgDaily > 0.005) {
            floor(currentBalance / avgDaily).toInt().coerceAtLeast(0)
        } else {
            null
        }

        return SpendAnalytics(
            todaySpend = todaySpend,
            avgDailySpend7d = avgDaily,
            totalSpend7d = total7d,
            estimatedDaysLeft = estimatedDays,
            points7d = points,
            sampleCount = sampleCount
        )
    }

    private fun loadDailyMap(): MutableMap<String, Double> {
        val raw = prefs.getString(KEY_DAILY_SPEND_JSON, null) ?: return mutableMapOf()
        val map = mutableMapOf<String, Double>()
        runCatching {
            val obj = JSONObject(raw)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.optDouble(k, 0.0)
                if (v >= 0.0 && !v.isNaN()) {
                    map[k] = v
                }
            }
        }
        return map
    }

    private fun encodeDailyMap(map: Map<String, Double>): String {
        val obj = JSONObject()
        for ((k, v) in map) {
            obj.put(k, v)
        }
        return obj.toString()
    }

    private fun pruneOldDays(map: MutableMap<String, Double>, maxDays: Int) {
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, -maxDays)
        val cutoff = formatDateKey(cal.timeInMillis)
        val iterator = map.keys.iterator()
        while (iterator.hasNext()) {
            if (iterator.next() < cutoff) {
                iterator.remove()
            }
        }
    }

    private fun formatDateKey(millis: Long): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(millis))

    private fun formatShortLabel(millis: Long): String =
        SimpleDateFormat("M/d", Locale.US).format(Date(millis))

    companion object {
        private const val PREFS_NAME = "deepseek_history_prefs"
        private const val KEY_LAST_BALANCE = "last_balance"
        private const val KEY_LAST_CURRENCY = "last_currency"
        private const val KEY_SAMPLE_COUNT = "sample_count"
        private const val KEY_DAILY_SPEND_JSON = "daily_spend_json"
        private const val MAX_DAYS_RETAINED = 35
    }
}
