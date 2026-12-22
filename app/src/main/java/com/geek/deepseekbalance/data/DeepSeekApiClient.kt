package com.geek.deepseekbalance.data

import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.HttpsURLConnection

sealed class ApiResult {
    data class Success(
        val isAvailable: Boolean,
        val currency: String,
        val totalBalance: String,
        val grantedBalance: String,
        val toppedUpBalance: String
    ) : ApiResult()

    data class Error(val message: String) : ApiResult()
}

object DeepSeekApiClient {

    private const val ENDPOINT = "https://api.deepseek.com/user/balance"
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 10_000

    fun fetchBalance(apiKey: String): ApiResult {
        var connection: HttpsURLConnection? = null
        return try {
            val url = URL(ENDPOINT)
            connection = (url.openConnection() as HttpsURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                useCaches = false
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
                setRequestProperty("User-Agent", "DeepSeekBalanceWidget/1.0")
            }

            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.use { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).readText()
            }.orEmpty()

            if (code == HttpURLConnection.HTTP_OK) {
                parseSuccess(body)
            } else {
                ApiResult.Error(mapHttpError(code))
            }
        } catch (_: UnknownHostException) {
            ApiResult.Error("无网络连接")
        } catch (_: SocketTimeoutException) {
            ApiResult.Error("请求超时")
        } catch (e: Exception) {
            ApiResult.Error("网络异常")
        } finally {
            connection?.disconnect()
        }
    }

    private fun parseSuccess(body: String): ApiResult {
        return try {
            val root = JSONObject(body)
            val isAvailable = root.optBoolean("is_available", false)
            val infos = root.optJSONArray("balance_infos")

            var chosen: JSONObject? = null
            if (infos != null && infos.length() > 0) {
                for (i in 0 until infos.length()) {
                    val item = infos.optJSONObject(i) ?: continue
                    if (chosen == null) chosen = item
                    if (item.optString("currency").equals("CNY", ignoreCase = true)) {
                        chosen = item
                        break
                    }
                }
            }

            if (chosen == null) {
                ApiResult.Success(
                    isAvailable = isAvailable,
                    currency = "CNY",
                    totalBalance = "0.00",
                    grantedBalance = "0.00",
                    toppedUpBalance = "0.00"
                )
            } else {
                ApiResult.Success(
                    isAvailable = isAvailable,
                    currency = chosen.optString("currency", "CNY"),
                    totalBalance = chosen.optString("total_balance", "0.00"),
                    grantedBalance = chosen.optString("granted_balance", "0.00"),
                    toppedUpBalance = chosen.optString("topped_up_balance", "0.00")
                )
            }
        } catch (_: Exception) {
            ApiResult.Error("响应解析失败")
        }
    }

    private fun mapHttpError(code: Int): String = when (code) {
        401 -> "API Key 无效 (401)"
        402 -> "余额不足 (402)"
        403 -> "无权限访问 (403)"
        429 -> "触发限流 (429)"
        in 500..599 -> "服务暂不可用 ($code)"
        else -> "请求失败 ($code)"
    }
}
