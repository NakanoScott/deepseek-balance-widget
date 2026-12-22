package com.geek.deepseekbalance.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowInsets
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.TextView
import android.widget.Toast
import com.geek.deepseekbalance.R
import com.geek.deepseekbalance.data.BalanceRepository
import com.geek.deepseekbalance.data.BalanceSnapshot
import com.geek.deepseekbalance.data.CapturedConsoleEndpoint
import com.geek.deepseekbalance.data.ConsoleUsageParser
import com.geek.deepseekbalance.data.SecureStorage

class ConsoleSyncActivity : Activity() {

    private lateinit var storage: SecureStorage
    private lateinit var webView: WebView
    private lateinit var txtStatus: TextView
    private lateinit var btnDone: TextView
    private lateinit var btnCapture: TextView

    private val mainHandler = Handler(Looper.getMainLooper())
    private val seenUrlsInSession = mutableSetOf<String>()
    private val seenPathsInSession = mutableSetOf<String>()

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_console_sync)

        storage = SecureStorage(this)
        applyInsets()

        webView = findViewById(R.id.console_webview)
        txtStatus = findViewById(R.id.txt_console_status)
        btnDone = findViewById(R.id.btn_console_done)
        btnCapture = findViewById(R.id.btn_console_capture)

        btnDone.setOnClickListener {
            captureCookiesAndToken()
            BalanceRepository.notifyStateChanged(this)
            finish()
        }

        btnCapture.setOnClickListener {
            triggerManualCapture()
        }

        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(webView, true)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = false
            displayZoomControls = false
        }

        webView.addJavascriptInterface(ConsoleJsBridge(), "DeepSeekBridge")
        webView.webChromeClient = WebChromeClient()
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                return false
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                view?.evaluateJavascript(JS_PASSIVE_HOOK, null)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                view?.evaluateJavascript(JS_PASSIVE_HOOK, null)
                captureCookiesAndToken()
                if (url != null && url.contains("platform.deepseek.com") && !url.contains("sign_in")) {
                    mainHandler.postDelayed({ runDomExtraction() }, 1800L)
                    mainHandler.postDelayed({ runDomExtraction() }, 4200L)
                }
            }
        }

        webView.loadUrl(BalanceSnapshot.USAGE_URL)
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        webView.removeJavascriptInterface("DeepSeekBridge")
        webView.destroy()
        super.onDestroy()
    }

    private fun applyInsets() {
        val toolbar = findViewById<View>(R.id.console_toolbar)
        val baseTop = toolbar.paddingTop
        toolbar.setOnApplyWindowInsetsListener { v, insets ->
            @Suppress("DEPRECATION")
            val top = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                insets.getInsets(WindowInsets.Type.systemBars()).top
            } else {
                insets.systemWindowInsetTop
            }
            v.setPadding(v.paddingLeft, baseTop + top, v.paddingRight, v.paddingBottom)
            insets
        }
        toolbar.requestApplyInsets()
    }

    private fun triggerManualCapture() {
        captureCookiesAndToken()
        runDomExtraction()
        Toast.makeText(this, "正在提取当前页面用量数据…", Toast.LENGTH_SHORT).show()
    }

    private fun captureCookiesAndToken() {
        val cookies = CookieManager.getInstance().getCookie("https://platform.deepseek.com")
        if (!cookies.isNullOrBlank()) {
            storage.saveConsoleAuth(token = null, cookies = cookies)
        }
        webView.evaluateJavascript(JS_READ_TOKEN, null)
    }

    private fun runDomExtraction() {
        webView.evaluateJavascript(JS_EXTRACT_DOM, null)
    }

    private fun markSynced(detail: String) {
        mainHandler.post {
            txtStatus.text = detail
            txtStatus.setTextColor(getColor(R.color.status_ok))
            BalanceRepository.notifyStateChanged(this)
        }
    }

    inner class ConsoleJsBridge {

        @JavascriptInterface
        fun onToken(rawToken: String?) {
            val cleaned = rawToken?.trim()?.removePrefix("\"")?.removeSuffix("\"")
            if (!cleaned.isNullOrBlank() && cleaned.length > 10) {
                val cookies = CookieManager.getInstance().getCookie("https://platform.deepseek.com")
                storage.saveConsoleAuth(token = cleaned, cookies = cookies)
            }
        }

        @JavascriptInterface
        fun onApiResponse(method: String?, url: String?, reqBody: String?, authHeader: String?, body: String?) {
            if (url.isNullOrBlank() || body.isNullOrBlank()) return
            if (!url.contains("platform.deepseek.com")) return

            val lowerUrl = url.lowercase()
            if (lowerUrl.contains("login") || lowerUrl.contains("logout") || lowerUrl.contains("captcha") || lowerUrl.contains("sign_in")) {
                return
            }

            val cookies = CookieManager.getInstance().getCookie("https://platform.deepseek.com")
            val bearer = authHeader?.trim()?.takeIf { it.length > 10 }
            if (bearer != null || !cookies.isNullOrBlank()) {
                storage.saveConsoleAuth(token = bearer, cookies = cookies)
            }

            val pathOnly = url.substringBefore('?')
            val prev = storage.loadConsoleUsage()
            val parseResult = ConsoleUsageParser.mergeJsonPayload(
                existing = prev,
                url = url,
                rawJson = body,
                accumulateAcrossModels = false
            )
            if (parseResult.extractedMetrics) {
                seenPathsInSession.add(pathOnly)
                seenUrlsInSession.add(url)
                val normalizedMethod = method?.uppercase()?.takeIf { it == "GET" || it == "POST" } ?: "GET"
                storage.saveCapturedEndpoint(
                    CapturedConsoleEndpoint(
                        method = normalizedMethod,
                        url = url,
                        body = if (normalizedMethod == "POST") reqBody?.takeIf { it.isNotBlank() } else null
                    )
                )
                val epCount = storage.getCapturedEndpoints().size
                val updated = parseResult.snapshot.copy(
                    capturedEndpointCount = epCount,
                    lastAutoSyncAtMillis = System.currentTimeMillis(),
                    lastAutoSyncNote = "已捕获 $epCount 个官网接口"
                )
                storage.saveConsoleUsage(updated)

                val tokHint = updated.todayTokens?.let { "今日 ${BalanceSnapshot.formatTokensRough(it)}" }
                    ?: updated.period30dTokens?.let { "30日 ${BalanceSnapshot.formatTokensRough(it)}" }
                    ?: "用量已同步"
                markSynced("已捕获 ${epCount}接口 · $tokHint")
            }
        }

        @JavascriptInterface
        fun onDomMetrics(json: String?) {
            if (json.isNullOrBlank()) return
            val prev = storage.loadConsoleUsage()
            val merged = ConsoleUsageParser.mergeDomSnapshot(prev, json)
            if (merged != prev) {
                storage.saveConsoleUsage(merged)
                val epCount = storage.getCapturedEndpoints().size
                val tokHint = merged.todayTokens?.let { "今日 ${BalanceSnapshot.formatTokens(it)} tok" }
                    ?: merged.period30dTokens?.let { "30日 ${BalanceSnapshot.formatTokens(it)} tok" }
                    ?: "已同步"
                val prefix = if (epCount > 0) "${epCount}接口 · " else "页面 · "
                markSynced("已同步 · $prefix$tokHint")
            }
        }
    }

    companion object {
        private val JS_PASSIVE_HOOK = """
            (function() {
                if (window.__dsHookedV2) return;
                window.__dsHookedV2 = true;
                function resolveFullUrl(raw) {
                    try { return new URL(raw, location.href).href; } catch (e) { return raw || ''; }
                }
                function readAuthFromHeaders(h) {
                    if (!h) return '';
                    try {
                        if (typeof h.get === 'function') return h.get('Authorization') || h.get('authorization') || '';
                        return h.Authorization || h.authorization || '';
                    } catch (e) { return ''; }
                }
                var origFetch = window.fetch;
                if (origFetch) {
                    window.fetch = function(input, init) {
                        var rawUrl = (typeof input === 'string') ? input : (input && input.url ? input.url : '');
                        var fullUrl = resolveFullUrl(rawUrl);
                        var method = (init && init.method) ? init.method : ((input && input.method) ? input.method : 'GET');
                        var reqBody = (init && typeof init.body === 'string') ? init.body : '';
                        var auth = readAuthFromHeaders(init && init.headers) || readAuthFromHeaders(input && input.headers);
                        return origFetch.apply(this, arguments).then(function(res) {
                            try {
                                if (fullUrl.indexOf('/api/') !== -1) {
                                    res.clone().text().then(function(txt) {
                                        if (txt && txt.length > 2 && txt.length < 500000 && (txt[0] === '{' || txt[0] === '[') && window.DeepSeekBridge) {
                                            window.DeepSeekBridge.onApiResponse(method, fullUrl, reqBody, auth, txt);
                                        }
                                    }).catch(function(){});
                                }
                            } catch (e) {}
                            return res;
                        });
                    };
                }
                var origOpen = XMLHttpRequest.prototype.open;
                var origSetHeader = XMLHttpRequest.prototype.setRequestHeader;
                var origSend = XMLHttpRequest.prototype.send;
                XMLHttpRequest.prototype.open = function(method, url) {
                    this.__dsMethod = method || 'GET';
                    this.__dsUrl = resolveFullUrl(url);
                    this.__dsAuth = '';
                    this.__dsBody = '';
                    return origOpen.apply(this, arguments);
                };
                XMLHttpRequest.prototype.setRequestHeader = function(k, v) {
                    if (k && k.toLowerCase() === 'authorization') this.__dsAuth = v;
                    return origSetHeader.apply(this, arguments);
                };
                XMLHttpRequest.prototype.send = function(body) {
                    if (typeof body === 'string') this.__dsBody = body;
                    this.addEventListener('load', function() {
                        try {
                            var u = this.__dsUrl || '';
                            var t = this.responseText || '';
                            if (u.indexOf('/api/') !== -1 && t.length > 2 && t.length < 500000 && (t[0] === '{' || t[0] === '[') && window.DeepSeekBridge) {
                                window.DeepSeekBridge.onApiResponse(this.__dsMethod || 'GET', u, this.__dsBody || '', this.__dsAuth || '', t);
                            }
                        } catch (e) {}
                    });
                    return origSend.apply(this, arguments);
                };
            })();
        """.trimIndent()

        private val JS_READ_TOKEN = """
            (function() {
                try {
                    var keys = ['userToken', 'token', 'access_token', 'auth_token'];
                    for (var i = 0; i < keys.length; i++) {
                        var v = localStorage.getItem(keys[i]);
                        if (v) {
                            try {
                                var parsed = JSON.parse(v);
                                if (parsed && parsed.value) v = parsed.value;
                            } catch (e) {}
                            if (typeof v === 'string' && v.length > 10 && window.DeepSeekBridge) {
                                window.DeepSeekBridge.onToken(v);
                                return;
                            }
                        }
                    }
                } catch (e) {}
            })();
        """.trimIndent()

        private val JS_EXTRACT_DOM = """
            (function() {
                try {
                    var bodyText = document.body ? (document.body.innerText || '') : '';
                    if (!bodyText || bodyText.length < 20) return;
                    var lines = bodyText.split(/\r?\n/).map(function(s){ return s.trim(); }).filter(Boolean);
                    var res = { isTodayRange: false, cumulativeSpend: '', periodSpend: '', requests: '', tokens: '' };
                    function parseNum(s) {
                        var c = (s || '').replace(/[^0-9.]/g, '');
                        return c ? parseFloat(c) : 0;
                    }
                    var bestTok = -1;
                    var bestReq = -1;
                    var bestSpend = -1;
                    for (var i = 0; i < lines.length; i++) {
                        var l = lines[i];
                        var next = (i + 1 < lines.length) ? lines[i + 1] : '';
                        if (l.indexOf('时间维度') !== -1 && (l.indexOf('今日') !== -1 || l.indexOf('今天') !== -1 || next === '今日' || next === '今天')) {
                            res.isTodayRange = true;
                        }
                        if (l === '今日' || l === '今天') {
                            res.isTodayRange = true;
                        }
                        if (l.indexOf('累计消费金额') !== -1 && !res.cumulativeSpend) {
                            res.cumulativeSpend = next;
                        } else if (l === '消费金额' || l === 'Total Cost') {
                            var sv = parseNum(next);
                            if (sv > bestSpend) { bestSpend = sv; res.periodSpend = next; }
                        } else if (l.indexOf('API 请求次数') !== -1 || l === 'API Requests') {
                            var rv = parseNum(next);
                            if (rv > bestReq) { bestReq = rv; res.requests = next; }
                        } else if (l === 'Tokens' || l === 'Token 用量') {
                            var tv = parseNum(next);
                            if (tv > bestTok) { bestTok = tv; res.tokens = next; }
                        }
                    }
                    if (window.DeepSeekBridge) {
                        window.DeepSeekBridge.onDomMetrics(JSON.stringify(res));
                    }
                } catch (e) {}
            })();
        """.trimIndent()
    }
}
