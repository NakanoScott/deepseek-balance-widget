package com.geek.deepseekbalance.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.geek.deepseekbalance.sync.LowBalanceNotifier
import com.geek.deepseekbalance.widget.WidgetRenderer
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.floor

object BalanceRepository {

    private const val MANUAL_DEBOUNCE_MS = 3_000L
    private const val AUTO_MIN_GAP_MS = 30L * 60 * 1000L

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val inFlight = AtomicBoolean(false)
    private val lastManualElapsedMs = AtomicLong(0L)
    private val listeners = CopyOnWriteArraySet<(BalanceSnapshot) -> Unit>()

    fun addListener(listener: (BalanceSnapshot) -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: (BalanceSnapshot) -> Unit) {
        listeners.remove(listener)
    }

    fun currentSnapshot(context: Context): BalanceSnapshot {
        return SecureStorage(context).loadSnapshot(isSyncing = inFlight.get())
    }

    fun currentAnalytics(context: Context): SpendAnalytics {
        val storage = SecureStorage(context)
        val snap = currentSnapshot(context)
        val currentBal = if (snap.hasData) snap.totalAmountOrNull() else null
        val local = BalanceHistoryStore(context).computeAnalytics(currentBal)
        val console = storage.loadConsoleUsage()

        if (!console.synced) {
            return local.copy(fromConsole = false, consoleExpired = console.sessionExpired)
        }

        // Build 7-day real daily points from console dailyMap, falling back per-day to local snapshots
        val cal = Calendar.getInstance()
        val todayKey = ConsoleUsageParser.todayDateKey(cal.timeInMillis)
        val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val shortFmt = SimpleDateFormat("M/d", Locale.US)
        cal.add(Calendar.DAY_OF_YEAR, -6)

        val points = ArrayList<DailySpendPoint>(7)
        var total7d = 0.0
        var activeDays = 0

        for (i in 0 until 7) {
            val key = dateFmt.format(Date(cal.timeInMillis))
            val isToday = key == todayKey
            val rec = console.dailyMap[key]
            val localPt = local.points7d.firstOrNull { it.dateKey == key }
            val spent = rec?.spent ?: localPt?.spent ?: 0.0
            val tokens = rec?.tokens ?: 0L
            val reqs = rec?.requests ?: 0L

            total7d += spent
            if (rec != null || spent > 0.0001) activeDays++
            points.add(
                DailySpendPoint(
                    dateKey = key,
                    label = if (isToday) "今日" else shortFmt.format(Date(cal.timeInMillis)),
                    spent = spent,
                    tokens = tokens,
                    requests = reqs,
                    isToday = isToday
                )
            )
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }

        val todayRec = console.dailyMap[todayKey]
        val todaySpend = console.todaySpend ?: todayRec?.spent ?: local.todaySpend
        val todayTokens = console.todayTokens ?: todayRec?.tokens
        val todayReqs = console.todayRequests ?: todayRec?.requests

        val avgDaily = when {
            activeDays > 0 && total7d > 0.005 -> total7d / activeDays
            console.period30dSpend != null && console.period30dSpend > 0.005 -> console.period30dSpend / 30.0
            else -> local.avgDailySpend7d
        }

        val estDays = if (currentBal != null && currentBal >= 0.0 && avgDaily > 0.005) {
            floor(currentBal / avgDaily).toInt().coerceAtLeast(0)
        } else {
            null
        }

        return SpendAnalytics(
            fromConsole = true,
            consoleExpired = console.sessionExpired,
            lastAutoSyncAtMillis = console.lastAutoSyncAtMillis,
            lastAutoSyncNote = console.lastAutoSyncNote,
            capturedEndpointCount = console.capturedEndpointCount,
            todaySpend = todaySpend,
            todayTokens = todayTokens,
            todayRequests = todayReqs,
            period30dSpend = console.period30dSpend,
            period30dTokens = console.period30dTokens,
            period30dRequests = console.period30dRequests,
            cumulativeSpend = console.cumulativeSpend,
            avgDailySpend7d = avgDaily,
            totalSpend7d = total7d,
            estimatedDaysLeft = estDays,
            points7d = points,
            sampleCount = local.sampleCount
        )
    }

    fun refreshAsync(
        context: Context,
        isManual: Boolean,
        onComplete: ((BalanceSnapshot) -> Unit)? = null
    ) {
        val appContext = context.applicationContext
        val storage = SecureStorage(appContext)
        val apiKey = storage.getApiKey()
        val hasConsole = storage.hasConsoleSession()

        if (apiKey.isNullOrBlank() && !hasConsole) {
            val empty = storage.loadSnapshot(isSyncing = false)
            notifyAll(appContext, empty)
            mainHandler.post { onComplete?.invoke(empty) }
            return
        }

        val settings = storage.loadSettings()
        val nowElapsed = SystemClock.elapsedRealtime()
        if (isManual) {
            val last = lastManualElapsedMs.get()
            if (last > 0L && nowElapsed - last < MANUAL_DEBOUNCE_MS) {
                val snap = storage.loadSnapshot(isSyncing = inFlight.get())
                mainHandler.post { onComplete?.invoke(snap) }
                return
            }
        } else {
            if (settings.quietHours.isQuietNow()) {
                val cached = storage.loadSnapshot(isSyncing = false)
                mainHandler.post { onComplete?.invoke(cached) }
                return
            }
            val cached = storage.loadSnapshot(isSyncing = false)
            val age = System.currentTimeMillis() - cached.updatedAtMillis
            if (cached.hasData && cached.lastError == null && age in 0 until AUTO_MIN_GAP_MS) {
                mainHandler.post { onComplete?.invoke(cached) }
                return
            }
        }

        if (!inFlight.compareAndSet(false, true)) {
            val snap = storage.loadSnapshot(isSyncing = true)
            mainHandler.post { onComplete?.invoke(snap) }
            return
        }

        if (isManual) {
            lastManualElapsedMs.set(nowElapsed)
        }

        val syncingState = storage.loadSnapshot(isSyncing = true)
        notifyAll(appContext, syncingState)

        executor.execute {
            val updated = try {
                var snap = storage.loadSnapshot(isSyncing = false)
                if (!apiKey.isNullOrBlank()) {
                    snap = when (val result = DeepSeekApiClient.fetchBalance(apiKey)) {
                        is ApiResult.Success -> {
                            val now = System.currentTimeMillis()
                            val totalVal = result.totalBalance.toDoubleOrNull()
                            if (totalVal != null) {
                                BalanceHistoryStore(appContext).recordObservation(totalVal, result.currency, now)
                            }
                            BalanceSnapshot(
                                hasKey = true,
                                hasData = true,
                                isAvailable = result.isAvailable,
                                currency = result.currency,
                                totalBalance = result.totalBalance,
                                grantedBalance = result.grantedBalance,
                                toppedUpBalance = result.toppedUpBalance,
                                updatedAtMillis = now,
                                lastError = null,
                                isSyncing = false
                            )
                        }
                        is ApiResult.Error -> snap.copy(
                            hasKey = true,
                            lastError = result.message,
                            isSyncing = false
                        )
                    }
                    storage.saveSnapshot(snap)
                    LowBalanceNotifier.evaluate(appContext, snap, storage)
                }

                // Also refresh DeepSeek Console usage metrics if user linked their console session
                if (hasConsole && !storage.loadConsoleUsage().sessionExpired) {
                    DeepSeekConsoleClient.refreshIfLinked(storage)
                }

                snap.copy(isSyncing = false)
            } finally {
                inFlight.set(false)
            }

            notifyAll(appContext, updated)
            mainHandler.post { onComplete?.invoke(updated) }
        }
    }

    fun notifyStateChanged(context: Context) {
        val appContext = context.applicationContext
        val snap = currentSnapshot(appContext)
        notifyAll(appContext, snap)
    }

    private fun notifyAll(context: Context, snapshot: BalanceSnapshot) {
        mainHandler.post {
            WidgetRenderer.renderAll(context, snapshot)
            listeners.forEach { it(snapshot) }
        }
    }
}
