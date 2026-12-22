# Module Guide — DeepSeek Balance Widget

This guide maps every package, class, layout, and data flow in `com.geek.deepseekbalance` so you can navigate and modify any part of the app quickly.

---

## 1. High-Level Architecture & Data Flow

```text
┌─────────────────────────────────────────────────────────────────────────┐
│                           DATA SOURCES                                  │
│                                                                         │
│  [1] Official API (sk- Key)             [2] Web Console (User Login)    │
│  GET api.deepseek.com/user/balance      platform.deepseek.com/usage     │
│            │                                     │                      │
│            ▼                                     ▼                      │
│     DeepSeekApiClient                 ConsoleSyncActivity (WebView)     │
│            │                          └─ Passive fetch/XHR + DOM bridge │
│            │                                     │                      │
│            │                          DeepSeekConsoleClient (GET/POST   │
│            │                           replay with rolling dates)       │
│            │                                     │                      │
│            │                                     ▼                      │
│            │                           ConsoleUsageParser               │
│            │                                     │                      │
│            └──────────────► BalanceRepository ◄──┘                      │
│                                │         │                              │
│          ┌─────────────────────┤         ├─────────────────────┐        │
│          ▼                     ▼         ▼                     ▼        │
│    SecureStorage      BalanceHistoryStore LowBalanceNotifier  Listeners │
│   (Keystore AES-GCM)  (Local fallback)   (Fire-once alert)      │       │
│                                                                 │       │
└─────────────────────────────────────────────────────────────────┼───────┘
                                                                  │
                     ┌────────────────────────────────────────────┤
                     ▼                                            ▼
               WidgetRenderer                               MainActivity
         (2x2 / 4x1 / 4x2 RemoteViews)               (Live 3-size previews,
         + WidgetSparklineRenderer (Bitmap)           SpendChartView, settings)
```

---

## 2. Package & File Reference

### `data/` — Models, Encryption, Networking, Parsing & Repository
| File | Responsibility |
| :--- | :--- |
| `data/BalanceModels.kt` | Core immutable models & enums: `RefreshInterval`, `WidgetTheme`, `WidgetFooterMode`, `QuietHoursPreset`, `WidgetSizeType`, `CapturedConsoleEndpoint`, `DailyConsoleRecord`, `ConsoleUsageSnapshot`, `SpendAnalytics`, `AppSettings`, `BalanceSnapshot` (includes `formatTokens`, `formatTokensRough`, `compactFooter`). |
| `data/SecureStorage.kt` | `SharedPreferences` + `AndroidKeyStore` (`AES/GCM/NoPadding`, 256-bit) encryption for `sk-` API Key, console Bearer token, and console cookies. Also stores `AppSettings`, cached `BalanceSnapshot`, `ConsoleUsageSnapshot`, and deduplicated `CapturedConsoleEndpoint` list. |
| `data/DeepSeekApiClient.kt` | Minimal `HttpsURLConnection` client for `GET https://api.deepseek.com/user/balance` (8s connect / 10s read timeout, prefers `CNY` entry, maps 401/402/403/429/5xx cleanly). |
| `data/ConsoleUsageParser.kt` | Schema-resilient JSON & DOM merger. Parses the 2026-08 `by_api_key/amount` payload (`series[].buckets[]` with uppercase `PROMPT_CACHE_HIT_TOKEN` + `PROMPT_CACHE_MISS_TOKEN` + `RESPONSE_TOKEN`, `REQUEST`, `tz`-aware Unix `time` buckets) as well as legacy multi-model payloads (`v4pro` + `v4.1-flash`), date-keyed maps, nested arrays, and DOM snapshots; zero-usage models never overwrite positive totals. |
| `data/DeepSeekConsoleClient.kt` | Replays captured `platform.deepseek.com` `GET`/`POST` endpoints during background/widget refreshes. Rolls timestamp/date/`tz` query & body params forward to a day-aligned 30-day window (or today for `bucket=3600`), auto-derives/synthesizes missing `by_api_key/amount`, `by_api_key/cost`, and `get_user_summary` endpoints, and detects 401/403/40002/40003 expiry without interrupting `sk-` balance sync. |
| `data/BalanceHistoryStore.kt` | Local fallback tracker recording positive balance drops per calendar day (filters out top-ups). Used when Console Sync is not linked. |
| `data/BalanceRepository.kt` | Single-threaded refresh coordinator (`ExecutorService`), single-flight concurrency lock (`AtomicBoolean`), 3s manual debounce, 30m auto-sync min gap, quiet-hours guard, and observer fan-out to `WidgetRenderer` & `MainActivity`. |

### `sync/` — Background Scheduling & Notifications
| File | Responsibility |
| :--- | :--- |
| `sync/RefreshScheduler.kt` | Schedules/cancels `JobScheduler` periodic job (`JOB_ID = 4096`, `NETWORK_TYPE_ANY`, `setPersisted(true)`). Cancels completely when interval is `MANUAL` or no widgets remain active. |
| `sync/RefreshJobService.kt` | `JobService` entrypoint invoking `BalanceRepository.refreshAsync(..., isManual = false)`. |
| `sync/BootReceiver.kt` | `BOOT_COMPLETED` receiver to restore `JobScheduler` schedule after reboot. |
| `sync/LowBalanceNotifier.kt` | Creates notification channel `low_balance_alert`, evaluates fire-once latch (`isLowAlertNotified`), posts notification with `前往充值` action (`TOP_UP_URL`), and resets latch once balance rises above threshold. |

### `widget/` — Home Screen Widgets & Bitmap Sparkline
| File | Responsibility |
| :--- | :--- |
| `widget/BaseDeepSeekWidgetProvider.kt` | Shared `AppWidgetProvider` base handling `onEnabled`, `onDisabled` (only cancels job when **all** 3 widget providers have 0 instances), `onUpdate`, and `ACTION_MANUAL_REFRESH` via `goAsync()`. |
| `widget/DeepSeekWidgetProvider.kt` | `2×2` Square Geek Card provider (`deepseek_widget_info.xml`, `widget_deepseek_balance.xml`). |
| `widget/DeepSeekWidgetCompactProvider.kt` | `4×1` Compact Strip provider (`deepseek_widget_4x1_info.xml`, `widget_deepseek_4x1.xml`). |
| `widget/DeepSeekWidgetDashboardProvider.kt` | `4×2` Wide Dashboard provider (`deepseek_widget_4x2_info.xml`, `widget_deepseek_4x2.xml`). |
| `widget/WidgetRenderer.kt` | Centralized `RemoteViews` builder & `ThemeStyle` palette resolver shared by all 3 widget sizes and `MainActivity` previews. |
| `widget/WidgetSparklineRenderer.kt` | High-DPI `Canvas` → `Bitmap` generator for the minimalist 7-day token bar chart (rightmost today bar highlighted in DeepSeek blue, theme-aware colors, graceful spend/baseline fallback). |

### `ui/` — Companion App & WebView Console Sync
| File | Responsibility |
| :--- | :--- |
| `ui/MainActivity.kt` | Single-screen dark geek configuration UI (`activity_main.xml`): header `充值 ↗`, 3-size live preview stage, one-tap widget pinning, 6-metric DeepSeek usage panel + 7-day chart + tap-to-inspect diagnostics dialog, theme/border/footer controls, low-balance alert controls, sync cadence & quiet hours, and API Key input with smart clipboard paste. |
| `ui/ConsoleSyncActivity.kt` | Visible WebView Activity (`activity_console_sync.xml`) pointing to `https://platform.deepseek.com/usage` with `DeepSeekBridge` (`@JavascriptInterface`: `onToken`, `onApiResponse`, `onDomMetrics`). |
| `ui/SpendChartView.kt` | Custom native `Canvas` 7-day bar chart view used in `MainActivity` (dashed mid grid, rounded gradient today bar, peak & today labels). |

### `res/` — Key Resource Groups
- **Card Backgrounds (8 files)**: `drawable/bg_card_{obsidian,oled,frosted,light}_{border,noborder}.xml`
- **Widget Action Buttons (3 files)**: `drawable/bg_widget_btn_{dark,frosted,light}.xml`
- **Status Dots (5 files)**: `drawable/dot_status_{ok,warn,err,idle,sync}.xml`
- **Vector Icons**: `ic_refresh`, `ic_refresh_light`, `ic_refresh_active`, `ic_topup_dark`, `ic_topup_light`, `ic_paste`, `ic_eye`, `ic_notify_alert`, `ic_launcher_{background,foreground}`
- **Widget Metadata**: `xml/deepseek_widget_info.xml` (`2×2`), `xml/deepseek_widget_4x1_info.xml` (`4×1`), `xml/deepseek_widget_4x2_info.xml` (`4×2`)

---

## 3. Common Extension Recipes

### A. Add a New Card Theme
1. Add enum entry to `WidgetTheme` in `data/BalanceModels.kt`.
2. Add `bg_card_<name>_border.xml` and `bg_card_<name>_noborder.xml` in `res/drawable/`.
3. Map the new theme inside `WidgetRenderer.resolveThemeStyle(...)` and `WidgetSparklineRenderer.renderTokenBars(...)`.
4. Add a chip in `res/layout/activity_main.xml` and wire it in `MainActivity.kt`.

### B. Add a New Widget Size / Layout
1. Create `res/xml/deepseek_widget_<size>_info.xml` and `res/layout/widget_deepseek_<size>.xml`.
2. Add enum value in `WidgetSizeType` (`BalanceModels.kt`).
3. Create a 3-line subclass of `BaseDeepSeekWidgetProvider` and register it in `AndroidManifest.xml`.
4. Add rendering branch in `WidgetRenderer.kt` (`allProviders`, `renderAll`, `buildViews`).

### C. Debug Console Token Parsing
1. In the app, tap the bottom status text (`txt_console_hint`) under **DEEPSEEK 用量统计** to open **控制台同步诊断** and inspect captured endpoints + parsed `todayTokens` / `period30dTokens`.
2. Check `ConsoleUsageParser.kt`:
   - `extractMetricsRecursively(...)` handles direct fields, `SUMMARY_WRAPPER_KEYS`, and sibling model summation.
   - `sumSplitTokens(...)` handles cache-hit/miss/reasoning token splits.
   - `extractDateKey(...)` and `normalizeDateString(...)` handle date strings and Unix timestamps.
3. Any change to `@JavascriptInterface` method names in `ConsoleSyncActivity.kt` must remain annotated with `@JavascriptInterface` (protected by `proguard-rules.pro`).
