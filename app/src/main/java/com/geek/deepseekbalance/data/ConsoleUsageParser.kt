package com.geek.deepseekbalance.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

data class ParseMergeResult(
    val snapshot: ConsoleUsageSnapshot,
    val extractedMetrics: Boolean
)

/**
 * Multi-model aware parser for DeepSeek Platform Console JSON payloads and DOM snapshots.
 *
 * Supports both the legacy payload shapes and the 2026-08 platform API shape:
 *   GET /api/v0/usage/by_api_key/amount?start=&end=&tz=
 *     -> biz_data.series[].buckets[] { time, usage: { PROMPT_CACHE_HIT_TOKEN, PROMPT_CACHE_MISS_TOKEN, RESPONSE_TOKEN, REQUEST } }
 *   GET /api/v0/usage/by_api_key/cost?start=&end=&tz=
 *     -> biz_data.data[].series[].buckets[] { time, cost: "1.85" }
 *
 * Tokens per bucket = PROMPT_CACHE_HIT_TOKEN + PROMPT_CACHE_MISS_TOKEN + RESPONSE_TOKEN
 * (PROMPT_TOKEN / input summary buckets are ignored so they are never double-counted).
 * Bucket timestamps are bucketed into calendar days using the `tz` offset in the request URL.
 */
object ConsoleUsageParser {

    private val SUMMARY_WRAPPER_KEYS = setOf("total", "summary", "all", "overall", "aggregate")

    private val SUMMARY_CUMULATIVE_KEYS = listOf(
        "total_cost", "cumulative_cost", "accumulated_cost", "total_consumption",
        "history_cost", "total_expense", "used_amount", "total_usage_cost"
    )

    private val DIRECT_COST_KEYS = listOf(
        "amount", "cost", "total_cost", "charge_amount", "fee", "expense", "price", "usd_amount", "cny_amount"
    )

    private val DIRECT_TOKEN_KEYS = listOf(
        "total_tokens", "tokens", "token_count", "total_token", "used_tokens", "token"
    )

    private val DIRECT_REQUEST_KEYS = listOf(
        "request_count", "requests", "total_requests", "req_count", "api_requests",
        "call_count", "api_calls", "request", "total_request"
    )

    private val HIT_TOKEN_KEYS = listOf(
        "prompt_cache_hit_token", "prompt_cache_hit_tokens",
        "input_cache_hit_token", "input_cache_hit_tokens",
        "cache_hit_token", "cache_hit_tokens", "cached_tokens"
    )

    private val MISS_TOKEN_KEYS = listOf(
        "prompt_cache_miss_token", "prompt_cache_miss_tokens",
        "input_cache_miss_token", "input_cache_miss_tokens",
        "cache_miss_token", "cache_miss_tokens", "uncached_tokens"
    )

    private val PROMPT_SUMMARY_TOKEN_KEYS = listOf(
        "prompt_tokens", "prompt_token", "input_tokens", "input_token"
    )

    private val OUTPUT_TOKEN_KEYS = listOf(
        "response_token", "response_tokens", "completion_tokens", "completion_token", "output_tokens", "output_token"
    )

    private val REASONING_TOKEN_KEYS = listOf("reasoning_tokens", "reasoning_token")

    private val DATE_STRING_KEYS = listOf("date", "day", "stat_date", "dt", "bill_date", "time_str", "label", "x")
    private val DATE_VALUE_KEYS = listOf("time", "timestamp", "ts", "start_time", "date_ts", "bucket_ts", "t", "create_time")

    private val TZ_PARAM_REGEX = Regex("""[?&]tz=(-?\d{1,6})(?:&|$)""")
    private val START_PARAM_REGEX = Regex("""[?&](?:start|start_time|starttime|start_ts|from|begin)=(\d{10,13})(?:&|$)""")
    private val END_PARAM_REGEX = Regex("""[?&](?:end|end_time|endtime|end_ts|to)=(\d{10,13})(?:&|$)""")
    private val MIN_EPOCH_MILLIS = 946_684_800_000L      // 2000-01-01
    private val MAX_EPOCH_MILLIS = 4_102_444_800_000L    // 2100-01-01

    fun mergeJsonPayload(
        existing: ConsoleUsageSnapshot,
        url: String,
        rawJson: String,
        nowMillis: Long = System.currentTimeMillis(),
        @Suppress("UNUSED_PARAMETER") accumulateAcrossModels: Boolean = false
    ): ParseMergeResult {
        val root = runCatching { JSONObject(rawJson) }.getOrNull()
            ?: return ParseMergeResult(existing, false)
        val payload = unwrapBizData(root) ?: root
        val zone = zoneFromUrl(url) ?: ZoneId.systemDefault()

        var cumulative = existing.cumulativeSpend
        var periodSpend = existing.period30dSpend
        var periodReqs = existing.period30dRequests
        var periodToks = existing.period30dTokens
        val dailyMap = existing.dailyMap.toMutableMap()
        var foundAnything = false

        val lowerUrl = url.lowercase(Locale.US)
        val isSummaryUrl = lowerUrl.contains("summary") || lowerUrl.contains("balance") || lowerUrl.contains("user")

        val flatObjects = mutableListOf<JSONObject>()
        collectObjects(payload, flatObjects, maxDepth = 5)

        val dayAgg = mutableMapOf<String, MutableDayMetric>()

        for (obj in flatObjects) {
            if (isSummaryUrl) {
                extractDouble(obj, SUMMARY_CUMULATIVE_KEYS)
                    ?.takeIf { it >= 0.0 }
                    ?.let { cumulative = maxOrKeep(cumulative, it); foundAnything = true }
                extractSummaryTotalCosts(obj)
                    ?.takeIf { it >= 0.0 }
                    ?.let { cumulative = maxOrKeep(cumulative, it); foundAnything = true }
            }
            extractDouble(obj, listOf("cumulative_cost", "accumulated_cost", "total_consumption", "history_cost", "accumulated_consumption"))
                ?.takeIf { it >= 0.0 }
                ?.let { cumulative = maxOrKeep(cumulative, it); foundAnything = true }

            // Date-keyed map: {"2026-12-22": { "v4pro": {...}, "v4.1-flash": {...} }}
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val normalizedDate = normalizeDateString(k) ?: continue
                val child = obj.opt(k)
                if (child is JSONObject) {
                    val m = extractMetricsRecursively(child, maxDepth = 4)
                    if (m.hasAny()) {
                        dayAgg.getOrPut(normalizedDate) { MutableDayMetric() }.add(m)
                        foundAnything = true
                    }
                } else if (child is JSONArray) {
                    for (idx in 0 until child.length()) {
                        val sub = child.optJSONObject(idx) ?: continue
                        val m = extractMetricsRecursively(sub, maxDepth = 4)
                        if (m.hasAny()) {
                            dayAgg.getOrPut(normalizedDate) { MutableDayMetric() }.add(m)
                            foundAnything = true
                        }
                    }
                }
            }
        }

        // Scan arrays of date-tagged items (legacy days[] / models[] and new series[].buckets[])
        val arrays = mutableListOf<JSONArray>()
        collectArrays(payload, arrays, maxDepth = 8)

        for (arr in arrays) {
            if (arr.length() == 0) continue
            for (i in 0 until minOf(arr.length(), 400)) {
                val item = arr.optJSONObject(i) ?: continue
                val dateKey = extractDateKey(item, zone) ?: continue
                val metrics = extractMetricsRecursively(item, maxDepth = 5)
                if (metrics.hasAny()) {
                    dayAgg.getOrPut(dateKey) { MutableDayMetric() }.add(metrics)
                    foundAnything = true
                }
            }
        }

        if (dayAgg.isNotEmpty()) {
            for ((dateKey, agg) in dayAgg) {
                val prev = dailyMap[dateKey]
                val mergedSpent = mergeDouble(prev?.spent, agg.spent, false)
                val mergedTokens = mergeLong(prev?.tokens, agg.tokens, false)
                val mergedReqs = mergeLong(prev?.requests, agg.requests, false)
                dailyMap[dateKey] = DailyConsoleRecord(
                    spent = mergedSpent,
                    tokens = mergedTokens,
                    requests = mergedReqs
                )
            }

            val todayKeyForWindow = todayDateKey(nowMillis, zone)
            val windowStart = java.time.LocalDate.parse(todayKeyForWindow).minusDays(29).toString()
            val windowRecords = dailyMap.filterKeys { it in windowStart..todayKeyForWindow }.values
            val sumSpent = windowRecords.sumOf { it.spent ?: 0.0 }
            val sumToks = windowRecords.sumOf { it.tokens ?: 0L }
            val sumReqs = windowRecords.sumOf { it.requests ?: 0L }
            val hasWindowScope = dayAgg.size >= 2 || windowRecords.size >= 2 ||
                isMultiDayRangePayload(payload, url) ||
                existing.period30dSpend != null || existing.period30dTokens != null || existing.period30dRequests != null
            if (hasWindowScope) {
                if (sumSpent > 0.0 || periodSpend == null) periodSpend = sumSpent
                if (sumToks > 0L || periodToks == null) periodToks = sumToks
                if (sumReqs > 0L || periodReqs == null) periodReqs = sumReqs
            }
        }

        if (!foundAnything) {
            return ParseMergeResult(existing, false)
        }

        val todayKey = todayDateKey(nowMillis, zone)
        var todaySpendOut = existing.todaySpend
        var todayReqsOut = existing.todayRequests
        var todayToksOut = existing.todayTokens

        if (dayAgg.isNotEmpty()) {
            val sameDayAsExisting = existing.syncedAtMillis > 0L &&
                todayDateKey(existing.syncedAtMillis, zone) == todayKey
            val todayRec = dailyMap[todayKey]
            todaySpendOut = when {
                todayRec?.spent != null -> mergeDouble(if (sameDayAsExisting) existing.todaySpend else null, todayRec.spent, false)
                sameDayAsExisting -> existing.todaySpend
                else -> null
            }
            todayToksOut = when {
                todayRec?.tokens != null -> mergeLong(if (sameDayAsExisting) existing.todayTokens else null, todayRec.tokens, false)
                sameDayAsExisting -> existing.todayTokens
                else -> null
            }
            todayReqsOut = when {
                todayRec?.requests != null -> mergeLong(if (sameDayAsExisting) existing.todayRequests else null, todayRec.requests, false)
                sameDayAsExisting -> existing.todayRequests
                else -> null
            }
        }

        val merged = existing.copy(
            synced = true,
            sessionExpired = false,
            syncedAtMillis = nowMillis,
            cumulativeSpend = cumulative,
            period30dSpend = periodSpend,
            period30dRequests = periodReqs,
            period30dTokens = periodToks,
            todaySpend = todaySpendOut,
            todayRequests = todayReqsOut,
            todayTokens = todayToksOut,
            dailyMap = dailyMap
        )
        return ParseMergeResult(merged, true)
    }

    fun mergeDomSnapshot(
        existing: ConsoleUsageSnapshot,
        rawDomJson: String,
        nowMillis: Long = System.currentTimeMillis()
    ): ConsoleUsageSnapshot {
        val obj = runCatching { JSONObject(rawDomJson) }.getOrNull() ?: return existing
        val isTodayRange = obj.optBoolean("isTodayRange", false)
        val cumulative = parseMoney(obj.optString("cumulativeSpend"))
        val periodSpend = parseMoney(obj.optString("periodSpend"))
        val periodReqs = parseInteger(obj.optString("requests"))
        val periodToks = parseInteger(obj.optString("tokens"))

        if (cumulative == null && periodSpend == null && periodReqs == null && periodToks == null) {
            return existing
        }

        val dailyMap = existing.dailyMap.toMutableMap()
        val todayKey = todayDateKey(nowMillis)

        var todaySpend = existing.todaySpend
        var todayReqs = existing.todayRequests
        var todayToks = existing.todayTokens
        var p30Spend = existing.period30dSpend
        var p30Reqs = existing.period30dRequests
        var p30Toks = existing.period30dTokens

        if (isTodayRange) {
            // JSON-derived daily buckets are authoritative; DOM text is only a fallback so a
            // mis-detected range label can never overwrite correctly parsed today values.
            val jsonToday = dailyMap[todayKey]
            if (periodSpend != null && jsonToday?.spent == null) todaySpend = maxOrKeep(todaySpend, periodSpend)
            if (periodReqs != null && jsonToday?.requests == null) todayReqs = maxOrKeepLong(todayReqs, periodReqs)
            if (periodToks != null && jsonToday?.tokens == null) todayToks = maxOrKeepLong(todayToks, periodToks)
            val prev = dailyMap[todayKey]
            dailyMap[todayKey] = DailyConsoleRecord(
                spent = jsonToday?.spent ?: todaySpend ?: prev?.spent,
                tokens = jsonToday?.tokens ?: todayToks ?: prev?.tokens,
                requests = jsonToday?.requests ?: todayReqs ?: prev?.requests
            )
        } else {
            if (periodSpend != null) p30Spend = maxOrKeep(p30Spend, periodSpend)
            if (periodReqs != null) p30Reqs = maxOrKeepLong(p30Reqs, periodReqs)
            if (periodToks != null) p30Toks = maxOrKeepLong(p30Toks, periodToks)
        }

        return existing.copy(
            synced = true,
            sessionExpired = false,
            syncedAtMillis = nowMillis,
            cumulativeSpend = cumulative ?: existing.cumulativeSpend,
            period30dSpend = p30Spend,
            period30dRequests = p30Reqs,
            period30dTokens = p30Toks,
            todaySpend = todaySpend,
            todayRequests = todayReqs,
            todayTokens = todayToks,
            dailyMap = dailyMap
        )
    }

    private fun mergeDouble(prev: Double?, incoming: Double?, accumulate: Boolean): Double? {
        if (incoming == null) return prev
        if (prev == null) return incoming
        if (accumulate) return prev + incoming
        // Never overwrite a positive reading with 0 from a zero-usage model response
        return if (incoming <= 0.0001 && prev > 0.0001) prev else incoming
    }

    private fun mergeLong(prev: Long?, incoming: Long?, accumulate: Boolean): Long? {
        if (incoming == null) return prev
        if (prev == null) return incoming
        if (accumulate) return prev + incoming
        return if (incoming == 0L && prev > 0L) prev else incoming
    }

    private fun maxOrKeep(prev: Double?, incoming: Double): Double =
        if (prev != null && prev > incoming) prev else incoming

    private fun maxOrKeepLong(prev: Long?, incoming: Long): Long =
        if (prev != null && prev > incoming) prev else incoming

    private data class MutableDayMetric(
        var spent: Double? = null,
        var tokens: Long? = null,
        var requests: Long? = null
    ) {
        fun hasAny(): Boolean = spent != null || tokens != null || requests != null
        fun add(other: MutableDayMetric) {
            other.spent?.let { spent = (spent ?: 0.0) + it }
            other.tokens?.let { tokens = (tokens ?: 0L) + it }
            other.requests?.let { requests = (requests ?: 0L) + it }
        }
    }

    private fun extractMetricsRecursively(obj: JSONObject, maxDepth: Int, depth: Int = 0): MutableDayMetric {
        val directCost = extractDouble(obj, DIRECT_COST_KEYS)
        val directTokens = extractLong(obj, DIRECT_TOKEN_KEYS) ?: sumSplitTokens(obj)
        val directReqs = extractLong(obj, DIRECT_REQUEST_KEYS)

        val result = MutableDayMetric(
            spent = directCost?.coerceAtLeast(0.0),
            tokens = directTokens?.coerceAtLeast(0L),
            requests = directReqs?.coerceAtLeast(0L)
        )

        if (depth >= maxDepth) return result
        if (result.spent != null && result.tokens != null && result.requests != null) return result

        // Check if an explicit summary wrapper exists first to avoid double-counting summary + per-model siblings
        val summaryAgg = MutableDayMetric()
        val siblingObjSum = MutableDayMetric()
        val siblingArrSum = MutableDayMetric()

        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val lowerK = k.lowercase(Locale.US)
            val child = obj.opt(k)
            if (child is JSONObject) {
                val sub = extractMetricsRecursively(child, maxDepth, depth + 1)
                if (sub.hasAny()) {
                    if (SUMMARY_WRAPPER_KEYS.contains(lowerK)) {
                        summaryAgg.add(sub)
                    } else {
                        // Sum ALL sibling model / key objects (e.g., series[] entries, v4pro + v4.1-flash)
                        siblingObjSum.add(sub)
                    }
                }
            } else if (child is JSONArray && child.length() > 0) {
                for (i in 0 until minOf(child.length(), 200)) {
                    val elem = child.optJSONObject(i) ?: continue
                    if (extractDateKey(elem) != null) continue
                    val sub = extractMetricsRecursively(elem, maxDepth, depth + 1)
                    if (sub.hasAny()) siblingArrSum.add(sub)
                }
            }
        }

        val childPreferred = MutableDayMetric(
            spent = summaryAgg.spent ?: siblingObjSum.spent ?: siblingArrSum.spent,
            tokens = summaryAgg.tokens ?: siblingObjSum.tokens ?: siblingArrSum.tokens,
            requests = summaryAgg.requests ?: siblingObjSum.requests ?: siblingArrSum.requests
        )

        if (result.spent == null) result.spent = childPreferred.spent
        if (result.tokens == null) result.tokens = childPreferred.tokens
        if (result.requests == null) result.requests = childPreferred.requests

        return result
    }

    /**
     * Sums the token components of a usage object.
     *
     * Platform buckets use uppercase enum keys such as PROMPT_CACHE_HIT_TOKEN / PROMPT_CACHE_MISS_TOKEN /
     * RESPONSE_TOKEN (plus REQUEST, which is a request count and must not be counted as tokens).
     * When split cache hit/miss buckets exist, the aggregate PROMPT_TOKEN / prompt_tokens bucket is ignored
     * to avoid double-counting input tokens.
     */
    private fun sumSplitTokens(obj: JSONObject): Long? {
        val hit = extractLong(obj, HIT_TOKEN_KEYS)
        val miss = extractLong(obj, MISS_TOKEN_KEYS)
        val output = extractLong(obj, OUTPUT_TOKEN_KEYS)
        val reasoning = extractLong(obj, REASONING_TOKEN_KEYS)
        val promptSummary = extractLong(obj, PROMPT_SUMMARY_TOKEN_KEYS)
        val prompt = when {
            hit != null || miss != null -> (hit ?: 0L) + (miss ?: 0L)
            else -> promptSummary
        }
        val reasoningExtra = if (output == null) (reasoning ?: 0L) else 0L
        return if (prompt != null || output != null || reasoningExtra > 0L) {
            (prompt ?: 0L) + (output ?: 0L) + reasoningExtra
        } else {
            null
        }
    }

    private fun unwrapBizData(root: JSONObject): JSONObject? {
        val data = root.optJSONObject("data") ?: return root
        return data.optJSONObject("biz_data") ?: data
    }

    private fun extractSummaryTotalCosts(obj: JSONObject): Double? {
        val arr = obj.optJSONArray("total_costs") ?: return null
        var fallback: Double? = null
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val amount = extractDouble(item, listOf("amount", "cost", "total")) ?: continue
            if (amount < 0.0) continue
            val currency = item.optString("currency", "").uppercase(Locale.US)
            if (currency == "CNY") return amount
            if (fallback == null) fallback = amount
        }
        return fallback
    }

    private fun collectObjects(node: Any?, out: MutableList<JSONObject>, maxDepth: Int, depth: Int = 0) {
        if (node == null || depth > maxDepth) return
        when (node) {
            is JSONObject -> {
                out.add(node)
                val keys = node.keys()
                while (keys.hasNext()) {
                    collectObjects(node.opt(keys.next()), out, maxDepth, depth + 1)
                }
            }
            is JSONArray -> {
                for (i in 0 until minOf(node.length(), 45)) {
                    collectObjects(node.opt(i), out, maxDepth, depth + 1)
                }
            }
        }
    }

    private fun collectArrays(node: Any?, out: MutableList<JSONArray>, maxDepth: Int, depth: Int = 0) {
        if (node == null || depth > maxDepth) return
        when (node) {
            is JSONArray -> {
                out.add(node)
                for (i in 0 until minOf(node.length(), 45)) {
                    collectArrays(node.opt(i), out, maxDepth, depth + 1)
                }
            }
            is JSONObject -> {
                val keys = node.keys()
                while (keys.hasNext()) {
                    collectArrays(node.opt(keys.next()), out, maxDepth, depth + 1)
                }
            }
        }
    }

    private fun normalizeDateString(raw: String): String? {
        val s = raw.trim()
        if (s.matches(Regex("""\d{4}-\d{2}-\d{2}.*"""))) {
            return s.substring(0, 10)
        }
        if (s.matches(Regex("""\d{4}/\d{2}/\d{2}.*"""))) {
            return s.substring(0, 10).replace('/', '-')
        }
        if (s.matches(Regex("""20\d{6}"""))) {
            return "${s.substring(0, 4)}-${s.substring(4, 6)}-${s.substring(6, 8)}"
        }
        return null
    }

    private fun extractDateKey(obj: JSONObject, zone: ZoneId = ZoneId.systemDefault()): String? {
        val fields = lowerCaseFieldMap(obj)
        for (k in DATE_STRING_KEYS) {
            val raw = fields[k]?.toString()?.trim().orEmpty()
            normalizeDateString(raw)?.let { return it }
        }
        for (k in DATE_VALUE_KEYS) {
            val value = fields[k] ?: continue
            when (value) {
                is Number -> epochToDateKey(value.toLong(), zone)?.let { return it }
                is String -> {
                    val s = value.trim()
                    normalizeDateString(s)?.let { return it }
                    s.toLongOrNull()?.let { epochToDateKey(it, zone)?.let { d -> return d } }
                }
            }
        }
        return null
    }

    private fun epochToDateKey(raw: Long, zone: ZoneId): String? {
        if (raw <= 0L) return null
        val millis = if (raw < 10_000_000_000L) raw * 1000L else raw
        if (millis !in MIN_EPOCH_MILLIS..MAX_EPOCH_MILLIS) return null
        return Instant.ofEpochMilli(millis).atZone(zone).toLocalDate().toString()
    }

    private fun lowerCaseFieldMap(obj: JSONObject): Map<String, Any?> {
        val result = HashMap<String, Any?>(obj.length() * 2)
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = obj.opt(k)
            if (v != null && v != JSONObject.NULL) {
                result[k.lowercase(Locale.US)] = v
            }
        }
        return result
    }

    private fun extractDouble(obj: JSONObject, keys: List<String>): Double? {
        val fields = lowerCaseFieldMap(obj)
        for (k in keys) {
            val v = fields[k.lowercase(Locale.US)] ?: continue
            when (v) {
                is Number -> return v.toDouble()
                is String -> v.replace(",", "").trim().toDoubleOrNull()?.let { return it }
            }
        }
        return null
    }

    private fun extractLong(obj: JSONObject, keys: List<String>): Long? {
        val fields = lowerCaseFieldMap(obj)
        for (k in keys) {
            val v = fields[k.lowercase(Locale.US)] ?: continue
            when (v) {
                is Number -> return v.toLong()
                is String -> {
                    val cleaned = v.replace(",", "").trim()
                    (cleaned.toLongOrNull() ?: cleaned.toDoubleOrNull()?.toLong())?.let { return it }
                }
            }
        }
        return null
    }

    private fun parseMoney(raw: String?): Double? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.replace(Regex("""[^0-9.\-]"""), "")
        return cleaned.toDoubleOrNull()?.takeIf { it >= 0.0 }
    }

    private fun parseInteger(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.replace(",", "").trim()
        val match = Regex("""([0-9]+(?:\.[0-9]+)?)\s*([KkMmBb万亿]?)""").find(cleaned) ?: return null
        val number = match.groupValues[1].toDoubleOrNull() ?: return null
        val multiplier = when (match.groupValues[2].uppercase(Locale.US)) {
            "K" -> 1_000.0
            "M" -> 1_000_000.0
            "B" -> 1_000_000_000.0
            "万" -> 10_000.0
            "亿" -> 100_000_000.0
            else -> 1.0
        }
        return (number * multiplier).toLong()
    }

    private fun isMultiDayRangePayload(payload: JSONObject, url: String): Boolean {
        fun toSeconds(raw: Long): Long = if (raw >= 10_000_000_000L) raw / 1000L else raw
        val pStart = payload.optLong("start", -1L)
        val pEnd = payload.optLong("end", -1L)
        if (pStart > 0L && pEnd > pStart) {
            return toSeconds(pEnd) - toSeconds(pStart) > 86_400L
        }
        val uStart = START_PARAM_REGEX.find(url)?.groupValues?.get(1)?.toLongOrNull() ?: return false
        val uEnd = END_PARAM_REGEX.find(url)?.groupValues?.get(1)?.toLongOrNull() ?: return false
        return toSeconds(uEnd) - toSeconds(uStart) > 86_400L
    }

    private fun zoneFromUrl(url: String): ZoneId? {
        val match = TZ_PARAM_REGEX.find(url) ?: return null
        val seconds = match.groupValues[1].toIntOrNull() ?: return null
        if (seconds < -12 * 3600 || seconds > 14 * 3600) return null
        return runCatching { ZoneOffset.ofTotalSeconds(seconds) }.getOrNull()
    }

    fun todayDateKey(nowMillis: Long = System.currentTimeMillis()): String =
        todayDateKey(nowMillis, ZoneId.systemDefault())

    private fun todayDateKey(nowMillis: Long, zone: ZoneId): String =
        Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate().toString()
}
