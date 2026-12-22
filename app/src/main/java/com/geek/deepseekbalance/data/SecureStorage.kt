package com.geek.deepseekbalance.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class SecureStorage(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveApiKey(rawKey: String) {
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) {
            clearApiKey()
            return
        }
        prefs.edit().putString(KEY_API_KEY_ENC, encrypt(trimmed)).apply()
    }

    fun getApiKey(): String? {
        val encoded = prefs.getString(KEY_API_KEY_ENC, null) ?: return null
        return runCatching { decrypt(encoded) }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    fun clearApiKey() {
        prefs.edit()
            .remove(KEY_API_KEY_ENC)
            .remove(KEY_HAS_DATA)
            .remove(KEY_IS_AVAILABLE)
            .remove(KEY_CURRENCY)
            .remove(KEY_TOTAL)
            .remove(KEY_GRANTED)
            .remove(KEY_TOPPED_UP)
            .remove(KEY_UPDATED_AT)
            .remove(KEY_LAST_ERROR)
            .putBoolean(KEY_LOW_ALERT_NOTIFIED, false)
            .apply()
    }

    // Encrypted DeepSeek Console session (Bearer userToken + Cookies + discovered API URLs)
    fun saveConsoleAuth(token: String?, cookies: String?) {
        val editor = prefs.edit()
        if (!token.isNullOrBlank()) {
            editor.putString(KEY_CONSOLE_TOKEN_ENC, encrypt(token.trim()))
        }
        if (!cookies.isNullOrBlank()) {
            editor.putString(KEY_CONSOLE_COOKIE_ENC, encrypt(cookies.trim()))
        }
        editor.putBoolean(KEY_CONSOLE_EXPIRED, false)
        editor.apply()
    }

    fun getConsoleToken(): String? {
        val encoded = prefs.getString(KEY_CONSOLE_TOKEN_ENC, null) ?: return null
        return runCatching { decrypt(encoded) }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    fun getConsoleCookies(): String? {
        val encoded = prefs.getString(KEY_CONSOLE_COOKIE_ENC, null) ?: return null
        return runCatching { decrypt(encoded) }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    fun hasConsoleSession(): Boolean =
        !getConsoleToken().isNullOrBlank() || !getConsoleCookies().isNullOrBlank()

    fun saveCapturedEndpoint(endpoint: CapturedConsoleEndpoint) {
        val list = getCapturedEndpoints().toMutableList()
        val newKey = endpointDedupeKey(endpoint)
        list.removeAll { endpointDedupeKey(it) == newKey }
        list.add(0, endpoint)
        val trimmed = list.take(12)
        val arr = JSONArray()
        for (e in trimmed) {
            val obj = JSONObject()
            obj.put("method", e.method.uppercase())
            obj.put("url", e.url)
            if (!e.body.isNullOrBlank()) obj.put("body", e.body)
            arr.put(obj)
        }
        prefs.edit().putString(KEY_CONSOLE_ENDPOINTS_JSON, arr.toString()).apply()
    }

    private fun endpointDedupeKey(e: CapturedConsoleEndpoint): String {
        val uri = runCatching { android.net.Uri.parse(e.url) }.getOrNull()
        val path = uri?.path ?: e.url.substringBefore('?')
        val stableParams = uri?.queryParameterNames
            ?.filter { name ->
                val l = name.lowercase()
                l !in setOf(
                    "start", "end", "start_time", "end_time", "starttime", "endtime", "begintime",
                    "from", "to", "begin", "start_ts", "end_ts", "startts", "endts",
                    "start_date", "end_date", "startdate", "enddate", "from_date", "to_date", "fromdate", "todate",
                    "_", "t"
                )
            }
            ?.sorted()
            ?.joinToString("&") { "$it=${uri.getQueryParameter(it)}" }
            .orEmpty()
        val bodySig = e.body?.let { it.replace(Regex("""\d{10,13}"""), "#").replace(Regex("""\d{4}-\d{2}-\d{2}"""), "#") }.orEmpty()
        return "${e.method.uppercase()}|$path|$stableParams|$bodySig"
    }

    fun getCapturedEndpoints(): List<CapturedConsoleEndpoint> {
        val raw = prefs.getString(KEY_CONSOLE_ENDPOINTS_JSON, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val result = ArrayList<CapturedConsoleEndpoint>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val url = obj.optString("url", "")
                if (url.isBlank()) continue
                result.add(
                    CapturedConsoleEndpoint(
                        method = obj.optString("method", "GET"),
                        url = url,
                        body = if (obj.has("body")) obj.optString("body") else null
                    )
                )
            }
            result
        }.getOrDefault(emptyList())
    }

    fun setConsoleSessionExpired(expired: Boolean) {
        prefs.edit().putBoolean(KEY_CONSOLE_EXPIRED, expired).apply()
    }

    fun clearConsoleSession() {
        prefs.edit()
            .remove(KEY_CONSOLE_TOKEN_ENC)
            .remove(KEY_CONSOLE_COOKIE_ENC)
            .remove(KEY_CONSOLE_URLS)
            .remove(KEY_CONSOLE_ENDPOINTS_JSON)
            .remove(KEY_CONSOLE_DATA_JSON)
            .putBoolean(KEY_CONSOLE_EXPIRED, false)
            .apply()
    }

    fun saveConsoleUsage(data: ConsoleUsageSnapshot) {
        val obj = JSONObject()
        obj.put("synced", data.synced)
        obj.put("syncedAtMillis", data.syncedAtMillis)
        obj.put("lastAutoSyncAtMillis", data.lastAutoSyncAtMillis)
        data.lastAutoSyncNote?.let { obj.put("lastAutoSyncNote", it) }
        data.cumulativeSpend?.let { obj.put("cumulativeSpend", it) }
        data.period30dSpend?.let { obj.put("period30dSpend", it) }
        data.period30dRequests?.let { obj.put("period30dRequests", it) }
        data.period30dTokens?.let { obj.put("period30dTokens", it) }
        data.todaySpend?.let { obj.put("todaySpend", it) }
        data.todayRequests?.let { obj.put("todayRequests", it) }
        data.todayTokens?.let { obj.put("todayTokens", it) }
        val dailyObj = JSONObject()
        for ((k, rec) in data.dailyMap) {
            val item = JSONObject()
            rec.spent?.let { item.put("spent", it) }
            rec.tokens?.let { item.put("tokens", it) }
            rec.requests?.let { item.put("requests", it) }
            dailyObj.put(k, item)
        }
        obj.put("dailyMap", dailyObj)
        prefs.edit()
            .putString(KEY_CONSOLE_DATA_JSON, obj.toString())
            .putBoolean(KEY_CONSOLE_EXPIRED, data.sessionExpired)
            .apply()
    }

    fun loadConsoleUsage(): ConsoleUsageSnapshot {
        val epCount = getCapturedEndpoints().size
        val raw = prefs.getString(KEY_CONSOLE_DATA_JSON, null)
            ?: return ConsoleUsageSnapshot(
                sessionExpired = prefs.getBoolean(KEY_CONSOLE_EXPIRED, false),
                capturedEndpointCount = epCount
            )
        return runCatching {
            val obj = JSONObject(raw)
            val dailyMap = mutableMapOf<String, DailyConsoleRecord>()
            val dailyObj = obj.optJSONObject("dailyMap")
            if (dailyObj != null) {
                val keys = dailyObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val item = dailyObj.optJSONObject(k) ?: continue
                    dailyMap[k] = DailyConsoleRecord(
                        spent = if (item.has("spent")) item.optDouble("spent") else null,
                        tokens = if (item.has("tokens")) item.optLong("tokens") else null,
                        requests = if (item.has("requests")) item.optLong("requests") else null
                    )
                }
            }
            ConsoleUsageSnapshot(
                synced = obj.optBoolean("synced", false),
                sessionExpired = prefs.getBoolean(KEY_CONSOLE_EXPIRED, false),
                syncedAtMillis = obj.optLong("syncedAtMillis", 0L),
                lastAutoSyncAtMillis = obj.optLong("lastAutoSyncAtMillis", 0L),
                lastAutoSyncNote = if (obj.has("lastAutoSyncNote")) obj.optString("lastAutoSyncNote") else null,
                capturedEndpointCount = epCount,
                cumulativeSpend = if (obj.has("cumulativeSpend")) obj.optDouble("cumulativeSpend") else null,
                period30dSpend = if (obj.has("period30dSpend")) obj.optDouble("period30dSpend") else null,
                period30dRequests = if (obj.has("period30dRequests")) obj.optLong("period30dRequests") else null,
                period30dTokens = if (obj.has("period30dTokens")) obj.optLong("period30dTokens") else null,
                todaySpend = if (obj.has("todaySpend")) obj.optDouble("todaySpend") else null,
                todayRequests = if (obj.has("todayRequests")) obj.optLong("todayRequests") else null,
                todayTokens = if (obj.has("todayTokens")) obj.optLong("todayTokens") else null,
                dailyMap = dailyMap
            )
        }.getOrDefault(ConsoleUsageSnapshot(capturedEndpointCount = epCount))
    }

    fun getRefreshInterval(): RefreshInterval =
        RefreshInterval.fromId(prefs.getString(KEY_REFRESH_INTERVAL, RefreshInterval.EVERY_2_HOURS.id))

    fun setRefreshInterval(interval: RefreshInterval) {
        prefs.edit().putString(KEY_REFRESH_INTERVAL, interval.id).apply()
    }

    fun loadSettings(): AppSettings {
        return AppSettings(
            refreshInterval = getRefreshInterval(),
            theme = WidgetTheme.fromId(prefs.getString(KEY_THEME, WidgetTheme.OBSIDIAN.id)),
            showBorder = prefs.getBoolean(KEY_SHOW_BORDER, true),
            footerMode = WidgetFooterMode.fromId(prefs.getString(KEY_FOOTER_MODE, WidgetFooterMode.TODAY_TOKENS.id)),
            alertThreshold = prefs.getFloat(KEY_ALERT_THRESHOLD, 10f).toDouble(),
            alertNotifyEnabled = prefs.getBoolean(KEY_ALERT_NOTIFY_ENABLED, true),
            quietHours = QuietHoursPreset.fromId(prefs.getString(KEY_QUIET_HOURS, QuietHoursPreset.H00_08.id))
        )
    }

    fun setTheme(theme: WidgetTheme) {
        prefs.edit().putString(KEY_THEME, theme.id).apply()
    }

    fun setShowBorder(show: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_BORDER, show).apply()
    }

    fun setFooterMode(mode: WidgetFooterMode) {
        prefs.edit().putString(KEY_FOOTER_MODE, mode.id).apply()
    }

    fun setAlertThreshold(threshold: Double) {
        prefs.edit()
            .putFloat(KEY_ALERT_THRESHOLD, threshold.coerceAtLeast(0.0).toFloat())
            .putBoolean(KEY_LOW_ALERT_NOTIFIED, false)
            .apply()
    }

    fun setAlertNotifyEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ALERT_NOTIFY_ENABLED, enabled).apply()
    }

    fun setQuietHours(preset: QuietHoursPreset) {
        prefs.edit().putString(KEY_QUIET_HOURS, preset.id).apply()
    }

    fun isLowAlertNotified(): Boolean = prefs.getBoolean(KEY_LOW_ALERT_NOTIFIED, false)

    fun setLowAlertNotified(notified: Boolean) {
        prefs.edit().putBoolean(KEY_LOW_ALERT_NOTIFIED, notified).apply()
    }

    fun saveSnapshot(snapshot: BalanceSnapshot) {
        prefs.edit()
            .putBoolean(KEY_HAS_DATA, snapshot.hasData)
            .putBoolean(KEY_IS_AVAILABLE, snapshot.isAvailable)
            .putString(KEY_CURRENCY, snapshot.currency)
            .putString(KEY_TOTAL, snapshot.totalBalance)
            .putString(KEY_GRANTED, snapshot.grantedBalance)
            .putString(KEY_TOPPED_UP, snapshot.toppedUpBalance)
            .putLong(KEY_UPDATED_AT, snapshot.updatedAtMillis)
            .putString(KEY_LAST_ERROR, snapshot.lastError)
            .apply()
    }

    fun loadSnapshot(isSyncing: Boolean = false): BalanceSnapshot {
        val hasKey = !getApiKey().isNullOrBlank()
        return BalanceSnapshot(
            hasKey = hasKey,
            hasData = prefs.getBoolean(KEY_HAS_DATA, false),
            isAvailable = prefs.getBoolean(KEY_IS_AVAILABLE, false),
            currency = prefs.getString(KEY_CURRENCY, "CNY") ?: "CNY",
            totalBalance = prefs.getString(KEY_TOTAL, "0.00") ?: "0.00",
            grantedBalance = prefs.getString(KEY_GRANTED, "0.00") ?: "0.00",
            toppedUpBalance = prefs.getString(KEY_TOPPED_UP, "0.00") ?: "0.00",
            updatedAtMillis = prefs.getLong(KEY_UPDATED_AT, 0L),
            lastError = prefs.getString(KEY_LAST_ERROR, null),
            isSyncing = isSyncing
        )
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun encrypt(plainText: String): String {
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val iv = cipher.iv
        val cipherText = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
        val combined = ByteArray(1 + iv.size + cipherText.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(cipherText, 0, combined, 1 + iv.size, cipherText.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        val ivLength = combined[0].toInt() and 0xFF
        val iv = combined.copyOfRange(1, 1 + ivLength)
        val cipherText = combined.copyOfRange(1 + ivLength, combined.size)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        val spec = GCMParameterSpec(128, iv)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), spec)
        val plainBytes = cipher.doFinal(cipherText)
        return String(plainBytes, StandardCharsets.UTF_8)
    }

    companion object {
        private const val PREFS_NAME = "deepseek_balance_prefs"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "deepseek_api_key_aes_gcm_v1"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"

        private const val KEY_API_KEY_ENC = "api_key_enc"
        private const val KEY_CONSOLE_TOKEN_ENC = "console_token_enc"
        private const val KEY_CONSOLE_COOKIE_ENC = "console_cookie_enc"
        private const val KEY_CONSOLE_URLS = "console_captured_urls"
        private const val KEY_CONSOLE_ENDPOINTS_JSON = "console_endpoints_json"
        private const val KEY_CONSOLE_DATA_JSON = "console_usage_json"
        private const val KEY_CONSOLE_EXPIRED = "console_session_expired"

        private const val KEY_REFRESH_INTERVAL = "refresh_interval"
        private const val KEY_THEME = "widget_theme"
        private const val KEY_SHOW_BORDER = "widget_show_border"
        private const val KEY_FOOTER_MODE = "widget_footer_mode"
        private const val KEY_ALERT_THRESHOLD = "alert_threshold"
        private const val KEY_ALERT_NOTIFY_ENABLED = "alert_notify_enabled"
        private const val KEY_LOW_ALERT_NOTIFIED = "low_alert_notified"
        private const val KEY_QUIET_HOURS = "quiet_hours"

        private const val KEY_HAS_DATA = "has_data"
        private const val KEY_IS_AVAILABLE = "is_available"
        private const val KEY_CURRENCY = "currency"
        private const val KEY_TOTAL = "total_balance"
        private const val KEY_GRANTED = "granted_balance"
        private const val KEY_TOPPED_UP = "topped_up_balance"
        private const val KEY_UPDATED_AT = "updated_at"
        private const val KEY_LAST_ERROR = "last_error"
    }
}
