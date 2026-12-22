package com.geek.deepseekbalance.data

import android.net.Uri
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale
import java.util.TimeZone
import javax.net.ssl.HttpsURLConnection

object DeepSeekConsoleClient {

    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 10_000

    private const val PLATFORM_BASE = "https://platform.deepseek.com"
    private const val AMOUNT_PATH = "/api/v0/usage/by_api_key/amount"
    private const val COST_PATH = "/api/v0/usage/by_api_key/cost"
    private const val SUMMARY_PATH = "/api/v0/users/get_user_summary"

    private val START_TS_NAMES = setOf(
        "start", "start_time", "starttime", "start_ts", "startts",
        "from", "begin", "begin_time", "begintime"
    )
    private val END_TS_NAMES = setOf(
        "end", "end_time", "endtime", "end_ts", "endts", "to", "stop_time", "stoptime"
    )
    private val START_DATE_NAMES = setOf("start_date", "startdate", "from_date", "fromdate")
    private val END_DATE_NAMES = setOf("end_date", "enddate", "to_date", "todate")
    private val DATE_ONLY_REGEX = Regex("""\d{4}-\d{2}-\d{2}""")
    private val AUTH_ERROR_REGEX = Regex("""["']?(?:biz_)?code["']?\s*:\s*["']?(?:401|40002|40003)["']?""")

    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private data class UsageWindow(
        val startSec: Long,
        val endSec: Long,
        val startDate: String,
        val endDate: String
    )

    fun refreshIfLinked(storage: SecureStorage) {
        if (!storage.hasConsoleSession()) return

        val token = storage.getConsoleToken()
        val cookies = storage.getConsoleCookies()
        val captured = storage.getCapturedEndpoints()
        var merged = storage.loadConsoleUsage()
        val now = System.currentTimeMillis()

        if (captured.isEmpty() && token.isNullOrBlank() && cookies.isNullOrBlank()) {
            storage.saveConsoleUsage(
                merged.copy(
                    lastAutoSyncNote = "未捕获官网用量接口，请重新进入「同步控制台」"
                )
            )
            return
        }

        // Include synthesized official endpoints even if the WebView capture missed them (e.g. after an
        // upgrade from a version that could not parse the by_api_key/amount response).
        val endpoints = effectiveEndpoints(captured, now)

        var successCount = 0
        var authFailed = false
        // Start from a clean per-refresh accumulator so merging multiple endpoints never double-counts old runs
        var fresh = ConsoleUsageSnapshot(
            synced = merged.synced,
            sessionExpired = false,
            syncedAtMillis = merged.syncedAtMillis,
            cumulativeSpend = merged.cumulativeSpend,
            period30dSpend = merged.period30dSpend,
            period30dRequests = merged.period30dRequests,
            period30dTokens = merged.period30dTokens,
            todaySpend = merged.todaySpend,
            todayRequests = merged.todayRequests,
            todayTokens = merged.todayTokens,
            dailyMap = merged.dailyMap
        )

        for ((idx, ep) in endpoints.take(12).withIndex()) {
            val refreshedUrl = refreshRollingDateParams(ep.url, now)
            val refreshedBody = ep.body?.let { refreshRollingJsonBody(it, now) }
            when (val outcome = executeEndpoint(ep.method, refreshedUrl, refreshedBody, token, cookies)) {
                is FetchOutcome.Ok -> {
                    val res = ConsoleUsageParser.mergeJsonPayload(
                        existing = fresh,
                        url = refreshedUrl,
                        rawJson = outcome.body,
                        nowMillis = now,
                        accumulateAcrossModels = false
                    )
                    if (res.extractedMetrics) {
                        fresh = res.snapshot
                        successCount++
                        // Persist whichever auto-derived endpoint actually worked so diagnostics show it.
                        if (idx >= captured.size) {
                            storage.saveCapturedEndpoint(
                                CapturedConsoleEndpoint(
                                    method = ep.method,
                                    url = refreshedUrl,
                                    body = refreshedBody
                                )
                            )
                        }
                    }
                }
                FetchOutcome.Unauthorized -> authFailed = true
                FetchOutcome.Ignored -> Unit
            }
        }
        merged = fresh

        if (successCount > 0) {
            val epCount = storage.getCapturedEndpoints().size
            storage.saveConsoleUsage(
                merged.copy(
                    sessionExpired = false,
                    lastAutoSyncAtMillis = now,
                    capturedEndpointCount = epCount,
                    lastAutoSyncNote = "官网已自动同步 ($successCount 个接口)"
                )
            )
        } else if (authFailed) {
            storage.saveConsoleUsage(
                merged.copy(
                    sessionExpired = true,
                    capturedEndpointCount = storage.getCapturedEndpoints().size,
                    lastAutoSyncNote = "官网登录态已过期，请重新登录"
                )
            )
        } else {
            storage.saveConsoleUsage(
                merged.copy(
                    capturedEndpointCount = storage.getCapturedEndpoints().size,
                    lastAutoSyncNote = "官网接口暂未返回新数据"
                )
            )
        }
    }

    /**
     * Captured endpoints plus any missing known platform endpoints.
     * If only one of amount/cost was captured, the sibling is derived from it (keeping its query params).
     */
    private fun effectiveEndpoints(
        captured: List<CapturedConsoleEndpoint>,
        nowMillis: Long
    ): List<CapturedConsoleEndpoint> {
        val result = captured.toMutableList()

        fun pathOf(url: String): String = url.substringBefore('?').trimEnd('/')
        fun hasPath(path: String): Boolean = result.any { pathOf(it.url) == PLATFORM_BASE + path }

        val costEp = result.firstOrNull { pathOf(it.url) == PLATFORM_BASE + COST_PATH }
        if (costEp != null && !hasPath(AMOUNT_PATH)) {
            result.add(costEp.copy(url = costEp.url.replace(COST_PATH, AMOUNT_PATH)))
        }
        val amountEp = result.firstOrNull { pathOf(it.url) == PLATFORM_BASE + AMOUNT_PATH }
        if (amountEp != null && !hasPath(COST_PATH)) {
            result.add(amountEp.copy(url = amountEp.url.replace(AMOUNT_PATH, COST_PATH)))
        }

        val deviceTzSec = TimeZone.getDefault().getOffset(nowMillis) / 1000
        val window = computeWindow(nowMillis, deviceTzSec, 30)
        val seeds = listOf(
            CapturedConsoleEndpoint(
                "GET",
                "$PLATFORM_BASE$AMOUNT_PATH?start=${window.startSec}&end=${window.endSec}&tz=$deviceTzSec"
            ),
            CapturedConsoleEndpoint(
                "GET",
                "$PLATFORM_BASE$COST_PATH?start=${window.startSec}&end=${window.endSec}&tz=$deviceTzSec"
            ),
            CapturedConsoleEndpoint("GET", "$PLATFORM_BASE$SUMMARY_PATH")
        )
        for (seed in seeds) {
            val seedPath = pathOf(seed.url)
            if (result.none { pathOf(it.url) == seedPath }) result.add(seed)
        }
        return result
    }

    private sealed class FetchOutcome {
        data class Ok(val body: String) : FetchOutcome()
        data object Unauthorized : FetchOutcome()
        data object Ignored : FetchOutcome()
    }

    private fun executeEndpoint(
        method: String,
        urlString: String,
        reqBody: String?,
        token: String?,
        cookies: String?
    ): FetchOutcome {
        var conn: HttpsURLConnection? = null
        return try {
            val parsed = URL(urlString)
            if (!parsed.host.equals("platform.deepseek.com", ignoreCase = true)) {
                return FetchOutcome.Ignored
            }
            val verb = if (method.equals("POST", ignoreCase = true)) "POST" else "GET"
            conn = (parsed.openConnection() as HttpsURLConnection).apply {
                requestMethod = verb
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                useCaches = false
                setRequestProperty("Accept", "application/json, text/plain, */*")
                setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Origin", PLATFORM_BASE)
                setRequestProperty("Referer", "$PLATFORM_BASE/usage")
                setRequestProperty("x-client-platform", "web")
                if (!token.isNullOrBlank()) {
                    val headerVal = if (token.startsWith("Bearer ", ignoreCase = true)) token else "Bearer $token"
                    setRequestProperty("Authorization", headerVal)
                }
                if (!cookies.isNullOrBlank()) {
                    setRequestProperty("Cookie", cookies)
                }
                if (verb == "POST" && !reqBody.isNullOrBlank()) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    OutputStreamWriter(outputStream, Charsets.UTF_8).use { it.write(reqBody) }
                }
            }

            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_UNAUTHORIZED || code == HttpURLConnection.HTTP_FORBIDDEN) {
                return FetchOutcome.Unauthorized
            }
            if (code != HttpURLConnection.HTTP_OK) {
                return FetchOutcome.Ignored
            }
            val body = conn.inputStream.use { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).readText()
            }
            // The platform returns HTTP 200 with code 40002/40003 when the session token is invalid.
            if (AUTH_ERROR_REGEX.containsMatchIn(body) || body.contains("unauthorized", ignoreCase = true)) {
                return FetchOutcome.Unauthorized
            }
            FetchOutcome.Ok(body)
        } catch (_: Exception) {
            FetchOutcome.Ignored
        } finally {
            conn?.disconnect()
        }
    }

    private fun deviceTzOffsetSeconds(nowMillis: Long): Int =
        TimeZone.getDefault().getOffset(nowMillis) / 1000

    /**
     * Computes [start, end) unix-second window aligned to calendar day boundaries in the given fixed UTC offset.
     * `startDate` = first day (inclusive), `endDate` = today (inclusive), both as yyyy-MM-dd.
     */
    private fun computeWindow(nowMillis: Long, tzOffsetSec: Int, days: Int): UsageWindow {
        val dayMs = 86_400_000L
        val localNow = nowMillis + tzOffsetSec * 1000L
        val todayIdx = Math.floorDiv(localNow, dayMs)
        val endSec = ((todayIdx + 1) * dayMs - tzOffsetSec * 1000L) / 1000L
        val startSec = endSec - days * (dayMs / 1000L)
        fun dateAt(dayIdx: Long): String =
            Instant.ofEpochSecond(dayIdx * 86_400L).atZone(ZoneOffset.UTC).toLocalDate().toString()
        return UsageWindow(
            startSec = startSec,
            endSec = endSec,
            startDate = dateAt(todayIdx - days + 1),
            endDate = dateAt(todayIdx)
        )
    }

    private fun refreshRollingDateParams(urlString: String, nowMillis: Long): String {
        return runCatching {
            val uri = Uri.parse(urlString)
            val paramNames = uri.queryParameterNames
            if (paramNames.isEmpty()) return urlString

            val tzOffsetSec = deviceTzOffsetSeconds(nowMillis)
            val bucket = uri.getQueryParameter("bucket")?.lowercase(Locale.US)
            val days = if (bucket == "3600" || bucket == "1h" || bucket == "hour") 1 else 30
            val window = computeWindow(nowMillis, tzOffsetSec, days)

            val builder = uri.buildUpon().clearQuery()
            for (name in paramNames) {
                val orig = uri.getQueryParameter(name) ?: continue
                val lower = name.lowercase(Locale.US)
                val numeric = orig.isNotEmpty() && orig.all { it.isDigit() }
                val replaced = when {
                    lower == "tz" -> tzOffsetSec.toString()
                    numeric && lower in END_TS_NAMES ->
                        if (orig.length >= 13) (window.endSec * 1000L).toString() else window.endSec.toString()
                    numeric && lower in START_TS_NAMES ->
                        if (orig.length >= 13) (window.startSec * 1000L).toString() else window.startSec.toString()
                    DATE_ONLY_REGEX.matches(orig) && lower in END_DATE_NAMES -> window.endDate
                    DATE_ONLY_REGEX.matches(orig) && lower in START_DATE_NAMES -> window.startDate
                    else -> orig
                }
                builder.appendQueryParameter(name, replaced)
            }
            builder.build().toString()
        }.getOrDefault(urlString)
    }

    private fun refreshRollingJsonBody(rawBody: String, nowMillis: Long): String {
        return runCatching {
            val obj = JSONObject(rawBody)
            val tzSec = deviceTzOffsetSeconds(nowMillis)
            val bucket = obj.optString("bucket", "").lowercase(Locale.US)
            val days = if (bucket == "3600" || bucket == "1h" || bucket == "hour") 1 else 30
            val window = computeWindow(nowMillis, tzSec, days)

            val keys = obj.keys()
            val toUpdate = mutableListOf<Pair<String, Any>>()
            while (keys.hasNext()) {
                val k = keys.next()
                val lower = k.lowercase(Locale.US)
                val v = obj.opt(k)
                val nv: Any? = when {
                    lower == "tz" -> if (v is Number) tzSec else tzSec.toString()
                    (lower in START_TS_NAMES || lower in END_TS_NAMES) -> {
                        val sec = if (lower in START_TS_NAMES) window.startSec else window.endSec
                        when (v) {
                            is Number -> if (v.toLong() >= 10_000_000_000L) sec * 1000L else sec
                            is String -> if (v.isNotEmpty() && v.all { it.isDigit() }) {
                                if (v.length >= 13) (sec * 1000L).toString() else sec.toString()
                            } else null
                            else -> null
                        }
                    }
                    DATE_ONLY_REGEX.matches(v as? String ?: "") && lower in END_DATE_NAMES -> window.endDate
                    DATE_ONLY_REGEX.matches(v as? String ?: "") && lower in START_DATE_NAMES -> window.startDate
                    else -> null
                }
                if (nv != null) toUpdate.add(k to nv)
            }
            for ((k, nv) in toUpdate) {
                obj.put(k, nv)
            }
            obj.toString()
        }.getOrDefault(rawBody)
    }
}
