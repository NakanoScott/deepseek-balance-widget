# Handoff Guide — DeepSeek Balance Widget (Android)

> **Purpose**: Context & operational handoff for continuing development in **T3code** (or any coding agent / IDE).
> **Current Version**: `v2.3.3` (`versionCode = 10`)
> **Application ID**: `com.geek.deepseekbalance`
> **Min / Target / Compile SDK**: `26` (Android 8.0) / `35` (Android 15) / `35`

---

## 1. Project Philosophy & Design Constraints

This is an ultra-lightweight, **zero-third-party-dependency** Android native Kotlin app (~**114 KB** R8-shrunk release APK) styled in a restrained **Geek Card** aesthetic (dark obsidian/OLED/frosted/light cards, monospace numerals, crisp hairline borders, zero bloat).

Keep these core constraints intact when extending:
1. **Zero external library bloat**: Uses only Android Framework APIs + Kotlin stdlib (AGP `9.3.1` built-in Kotlin). No AppCompat, Material, OkHttp, WorkManager, or chart libraries.
2. **Conservative network usage**: Never re-enable `android:updatePeriodMillis` in widget XMLs. All periodic syncs go through `JobScheduler` (`RefreshScheduler`) with conservative intervals (`仅手动` / `2h` / `6h` / `12h`), 30-minute auto-sync minimum gap, and night quiet hours (`QuietHoursPreset`). Manual refresh buttons always execute immediately (with a 3s anti-double-tap debounce).
3. **Local-only security**: Both the `sk-` API Key and the DeepSeek Console session (`userToken` + cookies) are encrypted with `AndroidKeyStore` (`AES/GCM/NoPadding`, 256-bit). `android:allowBackup="false"`, `android:usesCleartextTraffic="false"`.
4. **RemoteViews safety**: All 3 widget layouts must strictly use standard framework views (`LinearLayout`, `ImageView`, `ImageButton`, `TextView`) and `@RemotableViewMethod`-compatible calls (`setBackgroundResource`, `setBackgroundColor`, `setImageViewBitmap`, etc.).

---

## 2. Build & Verification Environment

Verified toolchain:
- **JDK 17**
- **Android SDK** with `platforms/android-35` and `build-tools/36.0.0`
- **Gradle 9.5.0** (wrapper included: `./gradlew`)
- **AGP**: `9.3.1` (built-in Kotlin; do **not** apply legacy `org.jetbrains.kotlin.android`)

### Build Debug & Release APKs
```bash
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk
./gradlew assembleDebug assembleRelease --no-daemon
```

### Output APKs
- Release (R8 minified, debug-signed for direct sideloading):
  `app/build/outputs/apk/release/app-release.apk`
- Debug:
  `app/build/outputs/apk/debug/app-debug.apk`

### Verify R8 Kept Classes & Signature
```bash
$ANDROID_HOME/build-tools/36.0.0/aapt2 dump badging \
  app/build/outputs/apk/release/app-release.apk | head -n 15

$ANDROID_HOME/build-tools/36.0.0/dexdump -f \
  app/build/outputs/apk/release/app-release.apk | grep -E "ConsoleSyncActivity|onToken|onApiResponse|onDomMetrics|SpendChartView|WidgetProvider"
```

---

## 3. Current Feature Inventory (`v2.3.3`)

- **Official Balance Sync (`sk-` API Key)**:
  - `GET https://api.deepseek.com/user/balance` (`DeepSeekApiClient`).
  - Smart clipboard paste extracts `sk-[A-Za-z0-9_-]{8,}` from raw text or `.env` lines.
- **DeepSeek Web Console Sync (`platform.deepseek.com/usage`)**:
  - `ConsoleSyncActivity` opens an in-app WebView where the user logs in legitimately (CAPTCHA/2FA handled by user).
  - Passive `fetch` + `XMLHttpRequest` hook resolves full URLs, captures `GET`/`POST` + request bodies + `Authorization` + cookies, and **only persists endpoints that yield real usage metrics**.
  - `ConsoleUsageParser` supports the 2026-08 platform API shape (`/api/v0/usage/by_api_key/amount|cost` → `series[].buckets[] { time, usage: { PROMPT_CACHE_HIT_TOKEN, PROMPT_CACHE_MISS_TOKEN, RESPONSE_TOKEN, REQUEST } }`), with `tz`-aware calendar-day bucketing, cache-split token sums (ignoring aggregate `PROMPT_TOKEN` to avoid double-counting), legacy multi-model payloads, date-keyed maps, and DOM fallback.
  - `DeepSeekConsoleClient` replays captured endpoints with rolling date/timestamp/tz updates (day-aligned 30-day window, hourly `bucket=3600` → today only), auto-derives/synthesizes the known `by_api_key/amount`, `by_api_key/cost`, and `get_user_summary` endpoints when capture missed them, and refreshes totals without double-counting overlapping ranges.
  - Built-in **「控制台同步诊断」** dialog (tap the status line under the analytics card in `MainActivity`) displays session status, parsed today/30d tokens, and captured endpoint paths.
- **Three Multi-Size Widgets (all with 7-day micro bar chart + rough today token readout like `今日 16M`)**:
  - `2×2` Square (`DeepSeekWidgetProvider`, `widget_deepseek_balance.xml`)
  - `4×1` Compact Strip (`DeepSeekWidgetCompactProvider`, `widget_deepseek_4x1.xml`)
  - `4×2` Wide Dashboard (`DeepSeekWidgetDashboardProvider`, `widget_deepseek_4x2.xml`, includes one-tap Top-Up button)
- **Appearance & UX**:
  - 4 themes (`OBSIDIAN`, `OLED`, `FROSTED`, `LIGHT`) × border toggle (`showBorder`).
  - Live multi-size preview stage in `MainActivity` with one-tap `requestPinAppWidget`.
  - Configurable footer metric (`今日 Token` / `同步时间` / `今日消耗` / `预计可用`).
- **Low Balance Alert & Quiet Hours**:
  - Threshold presets (`关闭` / `¥10` / `¥20` / `¥50`) + custom numeric threshold.
  - Fire-once notification latch (`LowBalanceNotifier`) with `前往充值` action (`https://platform.deepseek.com/top_up`), auto-resetting when balance recovers above threshold.
  - Night quiet hours (`OFF` / `23:00–07:00` / `00:00–08:00` / `01:00–09:00`) skip background auto-sync while keeping manual refresh instant.

---

## 4. Open Items & Watchouts for Next Session

1. **Real-Device Verification of `v2.3.3` Today Token Parsing**:
   - `v2.3.1` fixed "今日 Token" staying empty (only 30-day DOM total visible) by teaching `ConsoleUsageParser` the new `by_api_key/amount` uppercase bucket schema and letting `DeepSeekConsoleClient` synthesize/roll the `by_api_key` endpoints automatically.
   - `v2.3.2` fixed the in-app preview refresh animation clipping: only the icon drawable (`RotateDrawable` + `ObjectAnimator` on `level`) spins inside the button padding, while the button background stays static and unclipped.
   - `v2.3.3` changed compact widget/footer token labels (`formatTokensRough`) to fixed two-decimal K/M/B formatting (e.g. `20.41M`, `1.20B`).
   - After installing `v2.3.3`, tap the widget refresh button (or **「同步控制台 ↻」** once) and open **「控制台同步诊断」** (tap `txt_console_hint`): captured endpoints should now include `GET /api/v0/usage/by_api_key/amount` and `GET /api/v0/usage/by_api_key/cost`, and 今日 Token should show a value. If it still shows `--`, check the raw payload keys/units (e.g., a renamed bucket enum) with a 1-tap "Copy raw JSON snippet (redacted)" diagnostic option.
2. **Release Signing**:
   - Currently `buildTypes.release` uses `signingConfigs.getByName("debug")` so local sideloads upgrade smoothly across versions. If publishing or distributing externally, configure a dedicated release keystore in `app/build.gradle.kts`.
3. **Minor Cleanup Candidates**:
   - Legacy unused drawables `bg_widget_card.xml` and `bg_widget_refresh_btn.xml` are superseded by the 8 themed `bg_card_*` and 3 `bg_widget_btn_*` drawables (R8 shrinks them in release, safe to delete).
   - `SpendChartView.kt` currently uses `resources.displayMetrics.scaledDensity` (deprecated in API 34; can be replaced with `TypedValue.applyDimension(COMPLEX_UNIT_SP, ...)`).
4. **R8 Keep Rules**:
   - Keep `app/proguard-rules.pro` updated whenever adding new `AppWidgetProvider`, `JobService`, `BroadcastReceiver`, custom XML `View`, or `@JavascriptInterface` classes.
