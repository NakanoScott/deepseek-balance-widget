package com.geek.deepseekbalance.ui

import android.Manifest
import android.animation.ObjectAnimator
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.RotateDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.WindowInsets
import android.view.animation.LinearInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.geek.deepseekbalance.R
import com.geek.deepseekbalance.data.AppSettings
import com.geek.deepseekbalance.data.BalanceHistoryStore
import com.geek.deepseekbalance.data.BalanceRepository
import com.geek.deepseekbalance.data.BalanceSnapshot
import com.geek.deepseekbalance.data.QuietHoursPreset
import com.geek.deepseekbalance.data.RefreshInterval
import com.geek.deepseekbalance.data.SecureStorage
import com.geek.deepseekbalance.data.SpendAnalytics
import com.geek.deepseekbalance.data.WidgetFooterMode
import com.geek.deepseekbalance.data.WidgetSizeType
import com.geek.deepseekbalance.data.WidgetTheme
import com.geek.deepseekbalance.sync.RefreshScheduler
import com.geek.deepseekbalance.widget.DeepSeekWidgetCompactProvider
import com.geek.deepseekbalance.widget.DeepSeekWidgetDashboardProvider
import com.geek.deepseekbalance.widget.DeepSeekWidgetProvider
import com.geek.deepseekbalance.widget.WidgetRenderer
import com.geek.deepseekbalance.widget.WidgetSparklineRenderer

class MainActivity : Activity() {

    private lateinit var storage: SecureStorage
    private lateinit var historyStore: BalanceHistoryStore

    private var selectedPreviewSize: WidgetSizeType = WidgetSizeType.SQUARE_2X2
    private var keyVisible = false
    private val spinAnimations = mutableMapOf<ImageButton, ObjectAnimator>()

    // Header & Size Tabs
    private lateinit var btnHeaderTopup: TextView
    private lateinit var tabSize2x2: TextView
    private lateinit var tabSize4x1: TextView
    private lateinit var tabSize4x2: TextView
    private lateinit var btnPinWidget: Button

    // 2x2 Preview
    private lateinit var preview2x2Root: LinearLayout
    private lateinit var p2Dot: ImageView
    private lateinit var p2Brand: TextView
    private lateinit var p2Currency: TextView
    private lateinit var p2Balance: TextView
    private lateinit var p2Sparkline: ImageView
    private lateinit var p2Subtext: TextView
    private lateinit var p2Refresh: ImageButton

    // 4x1 Preview
    private lateinit var preview4x1Root: LinearLayout
    private lateinit var p41Dot: ImageView
    private lateinit var p41Brand: TextView
    private lateinit var p41Currency: TextView
    private lateinit var p41Balance: TextView
    private lateinit var p41Subtext: TextView
    private lateinit var p41Sparkline: ImageView
    private lateinit var p41TodayToken: TextView
    private lateinit var p41Refresh: ImageButton

    // 4x2 Preview
    private lateinit var preview4x2Root: LinearLayout
    private lateinit var p42Dot: ImageView
    private lateinit var p42Brand: TextView
    private lateinit var p42TimeMeta: TextView
    private lateinit var p42Currency: TextView
    private lateinit var p42Balance: TextView
    private lateinit var p42Sparkline: ImageView
    private lateinit var p42MetricPrimary: TextView
    private lateinit var p42MetricSecondary: TextView
    private lateinit var p42Divider: View
    private lateinit var p42Subtext: TextView
    private lateinit var p42StatusTag: TextView
    private lateinit var p42Topup: ImageButton
    private lateinit var p42Refresh: ImageButton

    // Analytics & Console Sync
    private lateinit var btnSyncConsole: TextView
    private lateinit var statTodayTokens: TextView
    private lateinit var statTodaySpend: TextView
    private lateinit var statTodayRequests: TextView
    private lateinit var stat30dTokens: TextView
    private lateinit var stat30dSpend: TextView
    private lateinit var statCumulativeSpend: TextView
    private lateinit var spendChart: SpendChartView
    private lateinit var txtConsoleHint: TextView
    private lateinit var btnClearConsole: TextView

    // Theme & Footer
    private lateinit var chipThemeObsidian: TextView
    private lateinit var chipThemeOled: TextView
    private lateinit var chipThemeFrosted: TextView
    private lateinit var chipThemeLight: TextView
    private lateinit var btnToggleBorder: TextView
    private lateinit var chipFooterTokens: TextView
    private lateinit var chipFooterTime: TextView
    private lateinit var chipFooterToday: TextView
    private lateinit var chipFooterDays: TextView

    // Low Balance Alert
    private lateinit var chipAlertOff: TextView
    private lateinit var chipAlert10: TextView
    private lateinit var chipAlert20: TextView
    private lateinit var chipAlert50: TextView
    private lateinit var inputCustomThreshold: EditText
    private lateinit var btnApplyThreshold: Button
    private lateinit var btnToggleNotify: TextView

    // Sync & Quiet Hours
    private lateinit var chipManual: TextView
    private lateinit var chip2h: TextView
    private lateinit var chip6h: TextView
    private lateinit var chip12h: TextView
    private lateinit var chipQuietOff: TextView
    private lateinit var chipQuiet23: TextView
    private lateinit var chipQuiet00: TextView
    private lateinit var chipQuiet01: TextView
    private lateinit var txtIntervalHint: TextView

    // API Key
    private lateinit var inputApiKey: EditText
    private lateinit var btnPasteKey: ImageButton
    private lateinit var btnToggleKey: ImageButton
    private lateinit var btnSaveKey: Button
    private lateinit var btnClearKey: Button

    private val snapshotListener: (BalanceSnapshot) -> Unit = { snapshot ->
        renderAll(snapshot)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        storage = SecureStorage(this)
        historyStore = BalanceHistoryStore(this)
        applySystemBarInsets()
        bindViews()
        setupInteractions()

        val existingKey = storage.getApiKey()
        if (!existingKey.isNullOrBlank()) {
            inputApiKey.setText(existingKey)
        }
        renderAll(BalanceRepository.currentSnapshot(this))
    }

    override fun onStart() {
        super.onStart()
        BalanceRepository.addListener(snapshotListener)
        renderAll(BalanceRepository.currentSnapshot(this))
    }

    override fun onStop() {
        BalanceRepository.removeListener(snapshotListener)
        stopAllSpins()
        super.onStop()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_POST_NOTIFICATIONS) {
            val granted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
            storage.setAlertNotifyEnabled(granted)
            if (!granted) {
                Toast.makeText(this, "未授予通知权限，低余额仍会在卡片上变色预警", Toast.LENGTH_SHORT).show()
            }
            renderAll(BalanceRepository.currentSnapshot(this))
        }
    }

    private fun applySystemBarInsets() {
        val content = findViewById<View>(R.id.main_content)
        val baseLeft = content.paddingLeft
        val baseTop = content.paddingTop
        val baseRight = content.paddingRight
        val baseBottom = content.paddingBottom
        content.setOnApplyWindowInsetsListener { v, insets ->
            @Suppress("DEPRECATION")
            val topInset = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                insets.getInsets(WindowInsets.Type.systemBars()).top
            } else {
                insets.systemWindowInsetTop
            }
            @Suppress("DEPRECATION")
            val bottomInset = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                insets.getInsets(WindowInsets.Type.systemBars()).bottom
            } else {
                insets.systemWindowInsetBottom
            }
            v.setPadding(baseLeft, baseTop + topInset, baseRight, baseBottom + bottomInset)
            insets
        }
        content.requestApplyInsets()
    }

    private fun bindViews() {
        btnHeaderTopup = findViewById(R.id.btn_header_topup)
        tabSize2x2 = findViewById(R.id.tab_size_2x2)
        tabSize4x1 = findViewById(R.id.tab_size_4x1)
        tabSize4x2 = findViewById(R.id.tab_size_4x2)
        btnPinWidget = findViewById(R.id.btn_pin_widget)

        preview2x2Root = findViewById(R.id.preview_2x2_root)
        p2Dot = findViewById(R.id.p2_dot)
        p2Brand = findViewById(R.id.p2_brand)
        p2Currency = findViewById(R.id.p2_currency)
        p2Balance = findViewById(R.id.p2_balance)
        p2Sparkline = findViewById(R.id.p2_sparkline)
        p2Subtext = findViewById(R.id.p2_subtext)
        p2Refresh = findViewById(R.id.p2_refresh)

        preview4x1Root = findViewById(R.id.preview_4x1_root)
        p41Dot = findViewById(R.id.p41_dot)
        p41Brand = findViewById(R.id.p41_brand)
        p41Currency = findViewById(R.id.p41_currency)
        p41Balance = findViewById(R.id.p41_balance)
        p41Subtext = findViewById(R.id.p41_subtext)
        p41Sparkline = findViewById(R.id.p41_sparkline)
        p41TodayToken = findViewById(R.id.p41_today_token)
        p41Refresh = findViewById(R.id.p41_refresh)

        preview4x2Root = findViewById(R.id.preview_4x2_root)
        p42Dot = findViewById(R.id.p42_dot)
        p42Brand = findViewById(R.id.p42_brand)
        p42TimeMeta = findViewById(R.id.p42_time_meta)
        p42Currency = findViewById(R.id.p42_currency)
        p42Balance = findViewById(R.id.p42_balance)
        p42Sparkline = findViewById(R.id.p42_sparkline)
        p42MetricPrimary = findViewById(R.id.p42_metric_primary)
        p42MetricSecondary = findViewById(R.id.p42_metric_secondary)
        p42Divider = findViewById(R.id.p42_divider)
        p42Subtext = findViewById(R.id.p42_subtext)
        p42StatusTag = findViewById(R.id.p42_status_tag)
        p42Topup = findViewById(R.id.p42_topup)
        p42Refresh = findViewById(R.id.p42_refresh)

        btnSyncConsole = findViewById(R.id.btn_sync_console)
        statTodayTokens = findViewById(R.id.stat_today_tokens)
        statTodaySpend = findViewById(R.id.stat_today_spend)
        statTodayRequests = findViewById(R.id.stat_today_requests)
        stat30dTokens = findViewById(R.id.stat_30d_tokens)
        stat30dSpend = findViewById(R.id.stat_30d_spend)
        statCumulativeSpend = findViewById(R.id.stat_cumulative_spend)
        spendChart = findViewById(R.id.spend_chart)
        txtConsoleHint = findViewById(R.id.txt_console_hint)
        btnClearConsole = findViewById(R.id.btn_clear_console)

        chipThemeObsidian = findViewById(R.id.chip_theme_obsidian)
        chipThemeOled = findViewById(R.id.chip_theme_oled)
        chipThemeFrosted = findViewById(R.id.chip_theme_frosted)
        chipThemeLight = findViewById(R.id.chip_theme_light)
        btnToggleBorder = findViewById(R.id.btn_toggle_border)
        chipFooterTokens = findViewById(R.id.chip_footer_tokens)
        chipFooterTime = findViewById(R.id.chip_footer_time)
        chipFooterToday = findViewById(R.id.chip_footer_today)
        chipFooterDays = findViewById(R.id.chip_footer_days)

        chipAlertOff = findViewById(R.id.chip_alert_off)
        chipAlert10 = findViewById(R.id.chip_alert_10)
        chipAlert20 = findViewById(R.id.chip_alert_20)
        chipAlert50 = findViewById(R.id.chip_alert_50)
        inputCustomThreshold = findViewById(R.id.input_custom_threshold)
        btnApplyThreshold = findViewById(R.id.btn_apply_threshold)
        btnToggleNotify = findViewById(R.id.btn_toggle_notify)

        chipManual = findViewById(R.id.chip_manual)
        chip2h = findViewById(R.id.chip_2h)
        chip6h = findViewById(R.id.chip_6h)
        chip12h = findViewById(R.id.chip_12h)
        chipQuietOff = findViewById(R.id.chip_quiet_off)
        chipQuiet23 = findViewById(R.id.chip_quiet_23)
        chipQuiet00 = findViewById(R.id.chip_quiet_00)
        chipQuiet01 = findViewById(R.id.chip_quiet_01)
        txtIntervalHint = findViewById(R.id.txt_interval_hint)

        inputApiKey = findViewById(R.id.input_api_key)
        btnPasteKey = findViewById(R.id.btn_paste_key)
        btnToggleKey = findViewById(R.id.btn_toggle_key)
        btnSaveKey = findViewById(R.id.btn_save_key)
        btnClearKey = findViewById(R.id.btn_clear_key)
    }

    private fun setupInteractions() {
        btnHeaderTopup.setOnClickListener { openTopUpPage() }
        p42Topup.setOnClickListener { openTopUpPage() }

        tabSize2x2.setOnClickListener { selectPreviewSize(WidgetSizeType.SQUARE_2X2) }
        tabSize4x1.setOnClickListener { selectPreviewSize(WidgetSizeType.COMPACT_4X1) }
        tabSize4x2.setOnClickListener { selectPreviewSize(WidgetSizeType.DASHBOARD_4X2) }

        val triggerRefresh = View.OnClickListener {
            if (storage.getApiKey().isNullOrBlank()) {
                Toast.makeText(this, "请先在下方保存 DeepSeek API Key", Toast.LENGTH_SHORT).show()
                inputApiKey.requestFocus()
                return@OnClickListener
            }
            BalanceRepository.refreshAsync(this, isManual = true)
        }
        p2Refresh.setOnClickListener(triggerRefresh)
        p41Refresh.setOnClickListener(triggerRefresh)
        p42Refresh.setOnClickListener(triggerRefresh)

        btnPinWidget.setOnClickListener { pinSelectedWidget() }

        btnSyncConsole.setOnClickListener {
            startActivity(Intent(this, ConsoleSyncActivity::class.java))
        }

        txtConsoleHint.setOnClickListener {
            showConsoleDiagnostics()
        }

        btnClearConsole.setOnClickListener {
            storage.clearConsoleSession()
            historyStore.clear()
            WidgetRenderer.renderAll(this)
            renderAll(BalanceRepository.currentSnapshot(this))
            Toast.makeText(this, "已断开控制台同步并清空统计", Toast.LENGTH_SHORT).show()
        }

        // Theme chips
        chipThemeObsidian.setOnClickListener { updateTheme(WidgetTheme.OBSIDIAN) }
        chipThemeOled.setOnClickListener { updateTheme(WidgetTheme.OLED) }
        chipThemeFrosted.setOnClickListener { updateTheme(WidgetTheme.FROSTED) }
        chipThemeLight.setOnClickListener { updateTheme(WidgetTheme.LIGHT) }

        btnToggleBorder.setOnClickListener {
            val next = !storage.loadSettings().showBorder
            storage.setShowBorder(next)
            applyVisualChange()
        }

        chipFooterTokens.setOnClickListener { updateFooterMode(WidgetFooterMode.TODAY_TOKENS) }
        chipFooterTime.setOnClickListener { updateFooterMode(WidgetFooterMode.UPDATED_TIME) }
        chipFooterToday.setOnClickListener { updateFooterMode(WidgetFooterMode.TODAY_SPEND) }
        chipFooterDays.setOnClickListener { updateFooterMode(WidgetFooterMode.ESTIMATED_DAYS) }

        // Alert threshold
        chipAlertOff.setOnClickListener { updateAlertThreshold(0.0) }
        chipAlert10.setOnClickListener { updateAlertThreshold(10.0) }
        chipAlert20.setOnClickListener { updateAlertThreshold(20.0) }
        chipAlert50.setOnClickListener { updateAlertThreshold(50.0) }

        btnApplyThreshold.setOnClickListener {
            val raw = inputCustomThreshold.text.toString().trim()
            val value = raw.toDoubleOrNull()
            if (value == null || value < 0.0) {
                Toast.makeText(this, "请输入有效数字（0 表示关闭）", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            hideKeyboard()
            updateAlertThreshold(value)
            Toast.makeText(
                this,
                if (value <= 0.0) "已关闭低余额预警" else "低余额阈值已设为 ${BalanceSnapshot.formatDecimal(value)}",
                Toast.LENGTH_SHORT
            ).show()
        }

        btnToggleNotify.setOnClickListener {
            val currentlyEnabled = storage.loadSettings().alertNotifyEnabled
            if (!currentlyEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_POST_NOTIFICATIONS)
                    return@setOnClickListener
                }
            }
            storage.setAlertNotifyEnabled(!currentlyEnabled)
            renderAll(BalanceRepository.currentSnapshot(this))
        }

        // Sync interval & Quiet hours
        chipManual.setOnClickListener { updateInterval(RefreshInterval.MANUAL) }
        chip2h.setOnClickListener { updateInterval(RefreshInterval.EVERY_2_HOURS) }
        chip6h.setOnClickListener { updateInterval(RefreshInterval.EVERY_6_HOURS) }
        chip12h.setOnClickListener { updateInterval(RefreshInterval.EVERY_12_HOURS) }

        chipQuietOff.setOnClickListener { updateQuietHours(QuietHoursPreset.OFF) }
        chipQuiet23.setOnClickListener { updateQuietHours(QuietHoursPreset.H23_07) }
        chipQuiet00.setOnClickListener { updateQuietHours(QuietHoursPreset.H00_08) }
        chipQuiet01.setOnClickListener { updateQuietHours(QuietHoursPreset.H01_09) }

        // Smart clipboard paste for sk- API keys
        btnPasteKey.setOnClickListener { pasteSmartApiKey() }

        btnToggleKey.setOnClickListener {
            keyVisible = !keyVisible
            val selection = inputApiKey.selectionEnd.coerceAtLeast(0)
            inputApiKey.inputType = if (keyVisible) {
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            } else {
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            }
            inputApiKey.typeface = Typeface.MONOSPACE
            inputApiKey.setSelection(selection.coerceAtMost(inputApiKey.text.length))
            btnToggleKey.alpha = if (keyVisible) 1.0f else 0.55f
        }
        btnToggleKey.alpha = 0.55f

        btnSaveKey.setOnClickListener {
            val raw = inputApiKey.text.toString().trim()
            if (raw.isEmpty()) {
                Toast.makeText(this, "请输入 API Key", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val previousKey = storage.getApiKey()
            if (previousKey != null && previousKey != raw) {
                historyStore.clear()
            }
            storage.saveApiKey(raw)
            RefreshScheduler.syncSchedule(this)
            hideKeyboard()
            BalanceRepository.refreshAsync(this, isManual = true)
            Toast.makeText(this, "已加密保存，正在刷新余额", Toast.LENGTH_SHORT).show()
        }

        btnClearKey.setOnClickListener {
            storage.clearApiKey()
            historyStore.clear()
            inputApiKey.setText("")
            RefreshScheduler.syncSchedule(this)
            BalanceRepository.notifyStateChanged(this)
            Toast.makeText(this, "已清除本机密钥与缓存", Toast.LENGTH_SHORT).show()
        }
    }

    private fun pasteSmartApiKey() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = clipboard?.primaryClip
        if (clip == null || clip.itemCount == 0) {
            Toast.makeText(this, "剪贴板为空", Toast.LENGTH_SHORT).show()
            return
        }
        val text = clip.getItemAt(0).coerceToText(this)?.toString().orEmpty().trim()
        if (text.isEmpty()) {
            Toast.makeText(this, "剪贴板无可用文本", Toast.LENGTH_SHORT).show()
            return
        }
        val skMatch = Regex("""sk-[A-Za-z0-9_-]{8,}""").find(text)
        val extracted = skMatch?.value ?: text.replace(Regex("\\s+"), "")
        inputApiKey.setText(extracted)
        inputApiKey.setSelection(extracted.length)
        Toast.makeText(
            this,
            if (skMatch != null) "已识别并填入 sk- 密钥" else "已粘贴剪贴板内容",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun openTopUpPage() {
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BalanceSnapshot.TOP_UP_URL)))
        }.onFailure {
            Toast.makeText(this, "未找到可用浏览器", Toast.LENGTH_SHORT).show()
        }
    }

    private fun selectPreviewSize(size: WidgetSizeType) {
        selectedPreviewSize = size
        renderAll(BalanceRepository.currentSnapshot(this))
    }

    private fun pinSelectedWidget() {
        val manager = AppWidgetManager.getInstance(this)
        val providerClass = when (selectedPreviewSize) {
            WidgetSizeType.SQUARE_2X2 -> DeepSeekWidgetProvider::class.java
            WidgetSizeType.COMPACT_4X1 -> DeepSeekWidgetCompactProvider::class.java
            WidgetSizeType.DASHBOARD_4X2 -> DeepSeekWidgetDashboardProvider::class.java
        }
        val provider = ComponentName(this, providerClass)
        if (manager.isRequestPinAppWidgetSupported) {
            manager.requestPinAppWidget(provider, null, null)
        } else {
            Toast.makeText(
                this,
                "当前桌面不支持快捷添加，请长按桌面选择「DeepSeek 余额 · ${selectedPreviewSize.label}」",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun updateTheme(theme: WidgetTheme) {
        storage.setTheme(theme)
        applyVisualChange()
    }

    private fun updateFooterMode(mode: WidgetFooterMode) {
        storage.setFooterMode(mode)
        applyVisualChange()
    }

    private fun updateAlertThreshold(threshold: Double) {
        storage.setAlertThreshold(threshold)
        applyVisualChange()
    }

    private fun updateInterval(interval: RefreshInterval) {
        storage.setRefreshInterval(interval)
        RefreshScheduler.syncSchedule(this)
        renderAll(BalanceRepository.currentSnapshot(this))
    }

    private fun updateQuietHours(preset: QuietHoursPreset) {
        storage.setQuietHours(preset)
        renderAll(BalanceRepository.currentSnapshot(this))
    }

    private fun applyVisualChange() {
        val snap = BalanceRepository.currentSnapshot(this)
        WidgetRenderer.renderAll(this, snap)
        renderAll(snap)
    }

    private fun renderAll(snapshot: BalanceSnapshot) {
        val settings = storage.loadSettings()
        val analytics = BalanceRepository.currentAnalytics(this)

        renderSizeTabs()
        renderPreviews(snapshot, settings, analytics)
        renderAnalytics(snapshot, analytics)
        renderAppearanceControls(settings)
        renderAlertControls(settings)
        renderSyncControls(settings)

        btnClearKey.visibility = if (snapshot.hasKey) View.VISIBLE else View.GONE
    }

    private fun renderSizeTabs() {
        applyChipGroup(
            listOf(
                tabSize2x2 to WidgetSizeType.SQUARE_2X2,
                tabSize4x1 to WidgetSizeType.COMPACT_4X1,
                tabSize4x2 to WidgetSizeType.DASHBOARD_4X2
            ),
            selectedPreviewSize
        )
        preview2x2Root.visibility = if (selectedPreviewSize == WidgetSizeType.SQUARE_2X2) View.VISIBLE else View.GONE
        preview4x1Root.visibility = if (selectedPreviewSize == WidgetSizeType.COMPACT_4X1) View.VISIBLE else View.GONE
        preview4x2Root.visibility = if (selectedPreviewSize == WidgetSizeType.DASHBOARD_4X2) View.VISIBLE else View.GONE
        btnPinWidget.text = "+ 添加 ${selectedPreviewSize.label}小组件到桌面"
    }

    private fun renderPreviews(snapshot: BalanceSnapshot, settings: AppSettings, analytics: SpendAnalytics) {
        val style = WidgetRenderer.resolveThemeStyle(this, settings.theme, settings.showBorder)
        val dotRes = WidgetRenderer.statusDotRes(snapshot, settings)
        val balColor = WidgetRenderer.balanceTextColor(this, snapshot, settings, style)
        val footerText = snapshot.compactFooter(settings, analytics)
        val footerColor = when {
            snapshot.isSyncing -> getColor(R.color.accent_blue)
            snapshot.lastError != null -> getColor(R.color.status_err)
            snapshot.hasData && snapshot.isLowBalance(settings.alertThreshold) -> style.warnTextColor
            else -> style.secondaryTextColor
        }
        val refreshIcon = if (snapshot.isSyncing) R.drawable.ic_refresh_active else style.refreshIconRes

        // 2x2
        preview2x2Root.setBackgroundResource(style.cardBgRes)
        p2Dot.setImageResource(dotRes)
        p2Brand.setTextColor(style.secondaryTextColor)
        p2Currency.text = snapshot.currencySymbol()
        p2Currency.setTextColor(style.symbolTextColor)
        p2Balance.text = snapshot.formattedBalance()
        p2Balance.setTextColor(balColor)
        p2Sparkline.setImageBitmap(WidgetSparklineRenderer.renderTokenBars(analytics, settings.theme))
        p2Subtext.text = footerText
        p2Subtext.setTextColor(footerColor)
        p2Refresh.setBackgroundResource(style.btnBgRes)

        // 4x1
        preview4x1Root.setBackgroundResource(style.cardBgRes)
        p41Dot.setImageResource(dotRes)
        p41Brand.setTextColor(style.secondaryTextColor)
        p41Currency.text = snapshot.currencySymbol()
        p41Currency.setTextColor(style.symbolTextColor)
        p41Balance.text = snapshot.formattedBalance()
        p41Balance.setTextColor(balColor)
        p41Subtext.text = when {
            snapshot.isSyncing -> "· 同步中"
            snapshot.lastError != null -> "· 异常"
            snapshot.hasData -> "· ${snapshot.formattedTime()}"
            else -> "· 待配置"
        }
        p41Subtext.setTextColor(if (snapshot.isSyncing) getColor(R.color.accent_blue) else style.mutedTextColor)
        p41Sparkline.setImageBitmap(WidgetSparklineRenderer.renderTokenBars(analytics, settings.theme, 246, 72))
        p41TodayToken.text = when {
            analytics.todayTokens != null -> "今日 ${BalanceSnapshot.formatTokensRough(analytics.todayTokens)}"
            analytics.period30dTokens != null -> "30日 ${BalanceSnapshot.formatTokensRough(analytics.period30dTokens)}"
            else -> "今日 --"
        }
        p41TodayToken.setTextColor(
            if ((analytics.todayTokens ?: 0L) > 0L) getColor(R.color.accent_blue) else style.secondaryTextColor
        )
        p41Refresh.setBackgroundResource(style.btnBgRes)

        // 4x2
        preview4x2Root.setBackgroundResource(style.cardBgRes)
        p42Dot.setImageResource(dotRes)
        p42Brand.setTextColor(style.secondaryTextColor)
        p42TimeMeta.text = when {
            snapshot.isSyncing -> "· 同步中"
            !snapshot.hasKey -> "· 待配置"
            snapshot.lastError != null -> "· 异常"
            snapshot.hasData -> "· ${snapshot.formattedTime()}"
            else -> "· 待刷新"
        }
        p42TimeMeta.setTextColor(if (snapshot.isSyncing) getColor(R.color.accent_blue) else style.mutedTextColor)
        p42Currency.text = snapshot.currencySymbol()
        p42Currency.setTextColor(style.symbolTextColor)
        p42Balance.text = snapshot.formattedBalance()
        p42Balance.setTextColor(balColor)
        p42Sparkline.setImageBitmap(WidgetSparklineRenderer.renderTokenBars(analytics, settings.theme, 348, 102))

        val sym = snapshot.currencySymbol()
        p42MetricPrimary.text = when {
            analytics.todayTokens != null -> "今日 ${BalanceSnapshot.formatTokensRough(analytics.todayTokens)}"
            analytics.period30dTokens != null -> "30日 ${BalanceSnapshot.formatTokensRough(analytics.period30dTokens)}"
            else -> "今日 --"
        }
        p42MetricPrimary.setTextColor(
            if ((analytics.todayTokens ?: 0L) > 0L) getColor(R.color.accent_blue) else style.secondaryTextColor
        )
        p42MetricSecondary.text = when {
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
        p42MetricSecondary.setTextColor(style.mutedTextColor)
        p42Divider.setBackgroundColor(style.dividerColor)
        p42Subtext.text = when {
            analytics.cumulativeSpend != null && analytics.period30dSpend != null ->
                "累计 $sym${BalanceSnapshot.formatDecimal(analytics.cumulativeSpend)} · 30日 $sym${BalanceSnapshot.formatDecimal(analytics.period30dSpend)}"
            analytics.cumulativeSpend != null ->
                "累计消费 $sym${BalanceSnapshot.formatDecimal(analytics.cumulativeSpend)}"
            else -> snapshot.breakdownLine()
        }
        p42Subtext.setTextColor(
            if (snapshot.lastError != null && !snapshot.hasData) getColor(R.color.status_err)
            else style.mutedTextColor
        )
        val (tagText, tagColor) = when {
            snapshot.isSyncing -> "SYNCING" to getColor(R.color.accent_blue)
            !snapshot.hasKey -> "SETUP" to style.mutedTextColor
            snapshot.lastError != null -> "ERR" to getColor(R.color.status_err)
            snapshot.hasData && snapshot.isCriticalBalance(settings.alertThreshold) -> "CRITICAL" to getColor(R.color.status_err)
            snapshot.hasData && snapshot.isLowBalance(settings.alertThreshold) -> "LOW" to style.warnTextColor
            snapshot.hasData && snapshot.isAvailable -> "READY" to getColor(R.color.status_ok)
            else -> "IDLE" to style.mutedTextColor
        }
        p42StatusTag.text = tagText
        p42StatusTag.setTextColor(tagColor)
        p42Topup.setBackgroundResource(style.btnBgRes)
        p42Topup.setImageResource(style.topUpIconRes)
        p42Refresh.setBackgroundResource(style.btnBgRes)

        val refreshViews = listOf(p2Refresh, p41Refresh, p42Refresh)
        if (snapshot.isSyncing) {
            refreshViews.forEach { startSpin(it, refreshIcon) }
        } else {
            stopAllSpins()
            refreshViews.forEach { it.setImageResource(refreshIcon) }
        }
    }

    private fun renderAnalytics(snapshot: BalanceSnapshot, analytics: SpendAnalytics) {
        val sym = snapshot.currencySymbol()
        statTodayTokens.text = analytics.todayTokens?.let { BalanceSnapshot.formatTokens(it) } ?: "--"
        statTodaySpend.text = "$sym${BalanceSnapshot.formatDecimal(analytics.todaySpend)}"
        statTodayRequests.text = analytics.todayRequests?.let { "${BalanceSnapshot.formatCount(it)} 次" } ?: "--"

        stat30dTokens.text = analytics.period30dTokens?.let { BalanceSnapshot.formatTokens(it) } ?: "--"
        stat30dSpend.text = analytics.period30dSpend?.let { "$sym${BalanceSnapshot.formatDecimal(it)}" } ?: "--"
        statCumulativeSpend.text = analytics.cumulativeSpend?.let { "$sym${BalanceSnapshot.formatDecimal(it)}" } ?: "--"

        spendChart.setData(analytics.points7d)

        val linked = storage.hasConsoleSession() || analytics.fromConsole
        btnClearConsole.visibility = if (linked) View.VISIBLE else View.GONE
        val syncTimeStr = if (analytics.lastAutoSyncAtMillis > 0L) {
            java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
                .format(java.util.Date(analytics.lastAutoSyncAtMillis))
        } else {
            null
        }
        txtConsoleHint.text = when {
            analytics.consoleExpired -> "控制台登录态已过期，请点击「同步控制台」重新登录"
            analytics.fromConsole && analytics.capturedEndpointCount > 0 -> {
                val note = analytics.lastAutoSyncNote ?: "已捕获 ${analytics.capturedEndpointCount} 个官网接口"
                if (syncTimeStr != null) "$note · $syncTimeStr · 小组件刷新可自动同步" else "$note · 小组件刷新可自动同步"
            }
            analytics.fromConsole -> "仅同步了页面快照（0接口），请重新进入「同步控制台」等待加载完成"
            else -> "点击右上角「同步控制台」导入真实 Token、请求次数与 30 日账单"
        }
        txtConsoleHint.setTextColor(
            getColor(
                when {
                    analytics.consoleExpired -> R.color.status_warn_text_dark
                    analytics.fromConsole && analytics.capturedEndpointCount == 0 -> R.color.status_warn_text_dark
                    else -> R.color.text_muted
                }
            )
        )
    }

    private fun renderAppearanceControls(settings: AppSettings) {
        applyChipGroup(
            listOf(
                chipThemeObsidian to WidgetTheme.OBSIDIAN,
                chipThemeOled to WidgetTheme.OLED,
                chipThemeFrosted to WidgetTheme.FROSTED,
                chipThemeLight to WidgetTheme.LIGHT
            ),
            settings.theme
        )

        btnToggleBorder.text = if (settings.showBorder) "开启" else "隐藏"
        btnToggleBorder.setBackgroundResource(
            if (settings.showBorder) R.drawable.bg_chip_selected else R.drawable.bg_chip_unselected
        )
        btnToggleBorder.setTextColor(
            getColor(if (settings.showBorder) R.color.text_primary else R.color.text_secondary)
        )

        applyChipGroup(
            listOf(
                chipFooterTokens to WidgetFooterMode.TODAY_TOKENS,
                chipFooterTime to WidgetFooterMode.UPDATED_TIME,
                chipFooterToday to WidgetFooterMode.TODAY_SPEND,
                chipFooterDays to WidgetFooterMode.ESTIMATED_DAYS
            ),
            settings.footerMode
        )
    }

    private fun renderAlertControls(settings: AppSettings) {
        val t = settings.alertThreshold
        val presetSelected = when {
            t <= 0.0 -> 0.0
            t == 10.0 -> 10.0
            t == 20.0 -> 20.0
            t == 50.0 -> 50.0
            else -> -1.0
        }
        applyChipGroup(
            listOf(
                chipAlertOff to 0.0,
                chipAlert10 to 10.0,
                chipAlert20 to 20.0,
                chipAlert50 to 50.0
            ),
            presetSelected
        )

        if (!inputCustomThreshold.hasFocus()) {
            if (presetSelected == -1.0 && t > 0.0) {
                inputCustomThreshold.setText(BalanceSnapshot.formatDecimal(t))
            } else {
                inputCustomThreshold.setText("")
            }
        }

        val notifyOn = settings.alertNotifyEnabled
        btnToggleNotify.text = if (notifyOn) "开启" else "关闭"
        btnToggleNotify.setBackgroundResource(
            if (notifyOn) R.drawable.bg_chip_selected else R.drawable.bg_chip_unselected
        )
        btnToggleNotify.setTextColor(
            getColor(if (notifyOn) R.color.text_primary else R.color.text_secondary)
        )
    }

    private fun renderSyncControls(settings: AppSettings) {
        applyChipGroup(
            listOf(
                chipManual to RefreshInterval.MANUAL,
                chip2h to RefreshInterval.EVERY_2_HOURS,
                chip6h to RefreshInterval.EVERY_6_HOURS,
                chip12h to RefreshInterval.EVERY_12_HOURS
            ),
            settings.refreshInterval
        )
        applyChipGroup(
            listOf(
                chipQuietOff to QuietHoursPreset.OFF,
                chipQuiet23 to QuietHoursPreset.H23_07,
                chipQuiet00 to QuietHoursPreset.H00_08,
                chipQuiet01 to QuietHoursPreset.H01_09
            ),
            settings.quietHours
        )

        val quietSuffix = if (settings.quietHours == QuietHoursPreset.OFF) {
            "全天按频率同步"
        } else {
            "${settings.quietHours.label} 暂停后台同步"
        }
        txtIntervalHint.text = "${settings.refreshInterval.description} · $quietSuffix"
    }

    private fun <T> applyChipGroup(items: List<Pair<TextView, T>>, selected: T) {
        for ((view, value) in items) {
            val active = value == selected
            view.setBackgroundResource(if (active) R.drawable.bg_chip_selected else R.drawable.bg_chip_unselected)
            view.setTextColor(getColor(if (active) R.color.text_primary else R.color.text_secondary))
        }
    }

    private fun startSpin(target: ImageButton, iconRes: Int) {
        if (spinAnimations.containsKey(target)) return
        // Rotate only the icon drawable inside the button's padded content box.
        // Rotating the whole ImageButton also spins its background and clips it against the row bounds.
        val icon = getDrawable(iconRes)?.mutate() ?: return
        val rotate = RotateDrawable().apply {
            drawable = icon
            level = 0
        }
        target.setImageDrawable(rotate)
        val anim = ObjectAnimator.ofInt(rotate, "level", 0, 10000).apply {
            duration = 900L
            repeatCount = ObjectAnimator.INFINITE
            interpolator = LinearInterpolator()
        }
        anim.start()
        spinAnimations[target] = anim
    }

    private fun stopAllSpins() {
        spinAnimations.values.forEach { it.cancel() }
        spinAnimations.clear()
    }

    private fun showConsoleDiagnostics() {
        val eps = storage.getCapturedEndpoints()
        val console = storage.loadConsoleUsage()
        val sb = StringBuilder()
        sb.append("会话状态: ").append(
            when {
                !storage.hasConsoleSession() -> "未登录"
                console.sessionExpired -> "已过期"
                else -> "有效"
            }
        ).append("\n")
        sb.append("今日 Token: ").append(console.todayTokens ?: "--").append("\n")
        sb.append("30日 Token: ").append(console.period30dTokens ?: "--").append("\n")
        sb.append("已捕获接口 (${eps.size}):\n")
        if (eps.isEmpty()) {
            sb.append("  (无)\n")
        } else {
            eps.forEachIndexed { idx, ep ->
                sb.append("  ${idx + 1}. ${ep.method} ${ep.url.removePrefix("https://platform.deepseek.com")}\n")
            }
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("控制台同步诊断")
            .setMessage(sb.toString().trim())
            .setPositiveButton("知道了", null)
            .show()
    }

    override fun onDestroy() {
        stopAllSpins()
        super.onDestroy()
    }

    private fun hideKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        currentFocus?.windowToken?.let { imm.hideSoftInputFromWindow(it, 0) }
    }

    companion object {
        private const val REQ_POST_NOTIFICATIONS = 3001
    }
}
