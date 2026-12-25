# DeepSeek Balance Widget

一个极简、零第三方依赖的 Android 原生 DeepSeek 余额与用量桌面小组件（Kotlin）。

> 非官方项目，与深度求索（DeepSeek）没有任何隶属或背书关系。Console 用量接口为平台网页端使用的私有接口，可能随平台调整而变化。

## 功能

- **官方余额同步**：使用 `sk-` API Key 调用 `https://api.deepseek.com/user/balance`，支持从剪贴板自动识别 Key。
- **控制台用量同步**：在应用内 WebView 中正常登录 `platform.deepseek.com/usage`，被动捕获用量接口请求；之后由后台自动回放同步，不保存密码。
  - 支持 2026-08 平台新版 `by_api_key/amount`、`by_api_key/cost` 接口及旧版多模型结构
  - 解析今日 / 30 日 Token、请求次数、消费金额、累计消费与 7 日柱状图
  - 若捕获时漏掉接口，会自动补齐官方 `amount` / `cost` / `get_user_summary` 端点
- **三种桌面小组件**：
  - `2×2` 方形极客卡片
  - `4×1` 紧凑横条
  - `4×2` 宽幅仪表卡片（含一键充值）
- **外观**：4 套主题（曜石黑 / 纯黑 OLED / 半透磨砂 / 极简浅色）、边框开关、页脚指标切换（今日 Token / 同步时间 / 今日消耗 / 预计可用）。
- **低余额提醒与静默时段**：阈值提醒（仅提醒一次，余额恢复后重置）、通知栏直达充值页；夜间静默时段暂停后台同步，手动刷新始终即时。
- **低功耗后台调度**：`JobScheduler` 周期刷新（仅手动 / 2 小时 / 6 小时 / 12 小时），30 分钟内不重复自动同步，开机后自动恢复调度。
- **本地安全**：API Key、控制台会话 token 与 cookies 均使用 `AndroidKeyStore` 的 AES-256-GCM 加密存储；禁止备份与明文流量。

## 截图

<p align="center">
  <img src="docs/screenshots/preview.jpg" alt="DeepSeek Balance Widget 主界面与 2×2 小组件预览" width="320" />
</p>

## 安装

从 [Releases](../../releases) 下载最新的 `app-release.apk` 侧载安装（Android 8.0 及以上）。

> 当前 Release 使用 debug 签名以便本地直接覆盖升级；如需正式分发，请配置自己的 release keystore。

## 构建

环境要求：JDK 17、Android SDK（compileSdk 35 / build-tools 36.0.0）。项目使用 AGP 9.3.1 内置 Kotlin 支持。

```bash
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk
./gradlew assembleDebug assembleRelease --no-daemon
```

产物：

- `app/build/outputs/apk/release/app-release.apk`
- `app/build/outputs/apk/debug/app-debug.apk`

## 使用

1. 安装并打开 App，粘贴你的 `sk-` API Key（用于余额）并刷新。
2. 如需 Token / 支出统计，点击「同步控制台 ↻」，在应用内 WebView 登录 `platform.deepseek.com`，等待用量页加载完成后返回。
3. 在 App 顶部选择小组件尺寸，点击「+ 添加小组件到桌面」，或在系统桌面手动添加。
4. 点击小组件刷新按钮可随时手动同步。

## 代码结构

- `app/src/main/java/com/geek/deepseekbalance/data/` — 数据模型、AES-GCM 安全存储、余额 API 客户端、控制台同步客户端、用量解析器、刷新协调器
- `app/src/main/java/com/geek/deepseekbalance/sync/` — `JobScheduler` 调度、开机恢复、低余额通知
- `app/src/main/java/com/geek/deepseekbalance/widget/` — 三种 `AppWidgetProvider`、`RemoteViews` 渲染与 7 日柱状图 Bitmap 生成
- `app/src/main/java/com/geek/deepseekbalance/ui/` — 主配置界面、控制台 WebView 同步页、自绘用量柱状图

详细模块说明见 [MODULE_GUIDE.md](MODULE_GUIDE.md)，配色与卡片风格规范见 [design.md](design.md)，开发交接与验证记录见 [handoff.md](handoff.md)。

## 技术栈

- Kotlin + Android Framework（无 AppCompat / Material / OkHttp / WorkManager 等第三方库）
- 仅使用 Android Framework APIs：`RemoteViews`、`AppWidgetProvider`、`JobScheduler`、`WebView`、`Canvas`、`AndroidKeyStore`
- Release 包经 R8 压缩，约 120 KB

## 免责声明

本项目的控制台同步功能依赖 DeepSeek 开放平台网页端的私有接口（`/api/v0/usage/by_api_key/*`、`/api/v0/users/get_user_summary` 等）。这些接口并非公开 API，可能随时调整或失效。请仅用于查询本人账号数据，并自行评估账号凭据存储风险。
