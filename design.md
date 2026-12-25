# DeepSeek Balance Widget — Design System (`design.md`)

> **风格名称**：Geek Card（极客卡片）
> **关键词**：深空黑 / 冷灰蓝、发丝级描边、克制的电光蓝点缀、等宽数字、零投影、高信息密度
> **适用范围**：Android 小组件卡片、配套配置页，以及任何希望复用这套视觉的项目（Web / 桌面 / 移动端均可直接取用十六进制色值与尺寸规范）

---

## 1. 设计理念

1. **暗色为底，层级靠明度而不是阴影**：背景是偏蓝的深黑（`#070A0F`），卡片通过 `#0B0F17 → #101621` 的微弱对角渐变与 1dp 发丝描边从背景中"浮"出来，全程不使用 `shadow` / `elevation`。
2. **一条电光蓝，只给最重要的东西**：`#4D8EFF` 仅用于主操作、当前选中态、今日柱状图、同步中状态；其余信息一律使用冷灰阶，避免"到处发光"。
3. **等宽数字 + 紧凑字距**：金额、Token、时间、品牌字样全部使用 `monospace`。大号金额字距略收紧（`-0.03em`），小号标签字距略放开（`0.06–0.14em`），形成"仪表盘/终端"气质。
4. **发丝线（hairline）美学**：1dp 边框、1dp 分隔线、1dp 虚线网格，颜色只比底色亮 8%–15%，保持工程感与秩序感。
5. **信息顺序固定**：状态点 + 品牌 → 主数字（余额） → 7 日柱状图 → 底部辅助指标；无论 2×2 / 4×1 / 4×2 都遵循同一套视觉语言。
6. **动效克制**：只有"同步中"时刷新图标匀速旋转（900ms/圈，线性）；旋转的只是图标，按钮底与描边保持静止，避免裁切和视觉噪音。

---

## 2. 色彩系统

### 2.1 基础中性色（暗色画布）

| Token | 色值 | 用途 |
| :--- | :--- | :--- |
| `bg.canvas` | `#070A0F` | App 窗口 / 页面最底层背景 |
| `bg.card.start` | `#101621` | 卡片渐变起点（315° 方向） |
| `bg.card.end` | `#0B0F17` | 卡片渐变终点 |
| `bg.panel` | `#0D121B` | 页面内次级面板（设置分区） |
| `bg.recessed` | `#080C12` | 输入框、未选中 Chip 的"凹陷"底色 |
| `bg.btn.surface` | `#151E2C` | 次级按钮 / 小组件图标按钮底色 |
| `border.hairline` | `#1F2B3D` | 卡片 / 面板 / 输入框描边 |
| `border.subtle` | `#27354A` | 次级按钮描边 |
| `divider.dark` | `#1C2636` | 卡片内部分隔线 |
| `divider.light` | `#D8E1EC` | 浅色主题分隔线 |
| `divider.frosted` | `#2EFFFFFF` | 磨砂主题分隔线（18% 白） |

### 2.2 强调色与状态色

| Token | 色值 | 用途 |
| :--- | :--- | :--- |
| `accent.blue` | `#4D8EFF` | 主按钮、选中 Chip 描边/文字、同步状态、今日 Token 高亮 |
| `accent.blue.dim` | `#1B2D4B` | 选中 Chip 底色 |
| `accent.blue.deep` | `#2563EB` | 今日柱状图渐变下端（暗色主题） |
| `accent.blue.bright` | `#60A5FA` | 今日柱状图渐变上端（暗色主题）/ 图表今日数值标签 |
| `status.ok` | `#22C55E` | 状态点：余额正常 / READY |
| `status.warn` | `#F59E0B` | 状态点：低余额 |
| `status.warn.text.dark` | `#FBBF24` | 暗色主题下的警告文字 |
| `status.warn.text.light` | `#D97706` | 浅色主题下的警告文字 |
| `status.err` | `#EF4444` | 状态点：错误 / 余额极低 |
| `status.idle` | `#64748B` | 状态点：未配置 / 空闲 |

### 2.3 文字色阶

| Token | 暗色主题 | 浅色主题 | 用途 |
| :--- | :--- | :--- | :--- |
| `text.primary` | `#F4F7FB` | `#0F172A` | 余额、主标题 |
| `text.secondary` | `#94A3B8` | `#475569` | 品牌字样、页脚主指标 |
| `text.muted` | `#667892` | `#64748B` | 时间戳、辅助说明、次要标签 |
| `text.symbol` | `#7285A0` | `#64748B` | 货币符号 `¥` / `$` |
| `text.tertiary`（图表） | `#64748B` / `#94A3B8` | — | 图表坐标标签、数值标签 |

> 配色整体基于 Slate 冷灰蓝体系（`#0F172A → #F8FAFC`），强调色使用偏电光的蓝（`#4D8EFF`），与 DeepSeek 品牌蓝保持同一色相。

---

## 3. 四套卡片主题

所有主题统一使用 **22dp 圆角**。卡片支持 `border` 开关（关闭时去掉 1dp 描边，其余不变）。

| 主题 | ID | 背景 | 描边（border=on） | 按钮底 | 图标色 | 文字色 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **曜石黑** Obsidian | `obsidian` | 315° 线性渐变 `#101621 → #0B0F17` | `1dp #1F2B3D` | `#151E2C` + `1dp #26354B` | 暗色图标 `#CBD5E1` | 暗色文字色阶 |
| **纯黑 OLED** | `oled` | 纯色 `#000000` | `1dp #222B38` | `#151E2C` + `1dp #26354B` | 暗色图标 `#CBD5E1` | 暗色文字色阶 |
| **半透磨砂** Frosted | `frosted` | 315° 半透明渐变 `#A60C1320 (65%) → #8C131D2E (55%)` | `1dp #40CBD5E1`（25% 白蓝） | `#2BFFFFFF`（17% 白）+ `1dp #3DFFFFFF` | 暗色图标 `#CBD5E1` | 暗色文字色阶 |
| **极简浅色** Light | `light` | 315° 线性渐变 `#F8FAFC → #EDF2F8` | `1dp #D4DEE9` | `#E5ECF5` + `1dp #CDD9E7` | 浅色图标 `#475569` | 浅色文字色阶 |

各主题图表（7 日 Token 柱状图）配色：

| 元素 | Obsidian / OLED | Frosted | Light |
| :--- | :--- | :--- | :--- |
| 历史柱 `past` | `#2B3E59` | `#66CBD5E1`（40% 白蓝） | `#C5D2E2` |
| 空 slot 占位柱 | `#1A2434` | `#33FFFFFF`（20% 白） | `#DCE5F0` |
| 基线 | `#1E293B` | `#30FFFFFF`（19% 白） | `#D5E0EC` |
| 今日柱（上 → 下渐变） | `#60A5FA → #2563EB` | `#60A5FA → #2563EB` | `#3B82F6 → #1D4ED8` |

---

## 4. 卡片风格规范（Geek Card）

### 4.1 卡片容器

| 属性 | 卡片（小组件 / 预览） | 页面内面板（Panel） |
| :--- | :--- | :--- |
| 圆角 | `22dp` | `18dp` |
| 背景 | 主题渐变或主题纯色 | 纯色 `#0D121B` |
| 描边 | `1dp` 主题描边色 | `1dp #1F2B3D` |
| 阴影 / elevation | 无 | 无 |
| 内边距（2×2） | 左 14 / 上 12 / 右 13 / 下 12 dp | 18dp 四边 |
| 内边距（4×1） | 左 15 / 上 8 / 右 12 / 下 8 dp | — |
| 内边距（4×2） | 左 18 / 上 13 / 右 14 / 下 12 dp | — |

**展示舞台（Preview Stage）**：用于在配置页里衬托卡片预览，`20dp` 圆角、135° 三段渐变 `#172338 → #101827 → #1A263C`、`1dp #223047` 描边、`18dp` 内边距。

### 4.2 卡片内部结构（自上而下）

```text
┌─────────────────────────────────────┐
│ ● DEEPSEEK                    [↻]   │  ① 状态行：7–8dp 状态点 + 品牌字 + 操作按钮
│                                     │
│ ¥ 5.05                              │  ② 主数字：货币符号（小号、偏下）+ 余额（大号等宽粗体）
│                                     │
│   ▂ ▃ ▃ ▆ ▃ ▅ █                     │  ③ 7 日柱状图（今日柱高亮渐变）
│                                     │
│ 今日 20.41M                         │  ④ 页脚指标行（单行、等宽）
└─────────────────────────────────────┘
```

1. **状态行**
   - 状态点：`8dp`（4×1 中为 `7dp`）实心圆，颜色由状态决定（同步中=电光蓝、正常=绿、低余额=橙、错误=红、未配置=灰）。
   - 品牌字：`DEEPSEEK`，全大写、`monospace`、粗体、`11.5sp`（4×2 为 `12sp`，4×1 为 `10.5sp`），颜色 `text.secondary`，字距 `0.06em`（4×2 为 `0.08em`）。
   - 右侧操作按钮：`34dp`（4×1 为 `38dp`），圆角 `12dp`，底色 `#151E2C`，`1dp #26354B` 描边，图标 `20dp`（内边距 7–8dp）。
2. **主数字（Hero Balance）**
   - 余额：`monospace` 粗体，自动缩放字号（2×2：34sp → 最小 19sp；4×1：28sp → 17sp；4×2：40sp → 22sp），`letterSpacing = -0.03em`（4×1 为 `-0.02em`），`includeFontPadding = false`，底部对齐。
   - 货币符号：`bold`，2×2 为 `18sp`，4×1 为 `16sp`，4×2 为 `22sp`，颜色 `text.symbol`，底部留 3–6dp 内边距与数字基线对齐。
   - 低余额 / 极低余额时余额文字切换为警告色 / 错误色。
3. **7 日柱状图**（详见第 6 节）
4. **页脚指标行**
   - 单行 `maxLines=1`、`ellipsize=end`、`monospace`、`11.5sp`（4×1 小标签 `10.5sp`），颜色默认 `text.secondary`；同步中为电光蓝；异常为错误红；低余额为警告色。
   - 2×2 页脚可切换：`今日 Token` / `同步时间` / `今日消耗` / `预计可用`。
   - Token 数值统一两位小数：`20.41M`、`1.20B`、`12.34K`（`<1000` 显示整数）。
   - 4×1 左下信息区：品牌 + 时间戳 + 余额；右侧 82dp 栏为柱状图 + `今日 20.41M`；最右为刷新按钮。
   - 4×2 中部：左侧余额，右侧 116dp 栏（柱状图 + 今日 Token + 今日消耗/请求数/预计天数）；底部细分隔线（`1dp #1C2636`）+ 累计/30 日消费 + 状态标签（`READY / LOW / ERR / SYNCING / IDLE`，`11sp`，字距 `0.06em`）。

### 4.3 状态标签（4×2 / App）

| 状态 | 文案 | 颜色 |
| :--- | :--- | :--- |
| 同步中 | `SYNCING` | `#4D8EFF` |
| 未配置 | `SETUP` / `IDLE` | `#667892` |
| 异常 | `ERR` | `#EF4444` |
| 极低余额 | `CRITICAL` | `#EF4444` |
| 低余额 | `LOW` | `#FBBF24` |
| 正常 | `READY` | `#22C55E` |

---

## 5. 组件规范

### 5.1 按钮

| 组件 | 尺寸 | 圆角 | 背景 | 描边 | 文字/图标 | 点按反馈 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| 主按钮（添加小组件） | 高 `48dp`，通栏 | `12dp` | `#4D8EFF` | 无 | `#FFFFFF`，`14.5sp` 粗体等宽 | `ripple #40FFFFFF` |
| 小组件图标按钮 | `34dp`（4×1：`38dp`） | `12dp` | `#151E2C` | `1dp #26354B` | `20dp` 图标，`centerInside`，内边距 7–8dp | `ripple #334D8EFF`（20% 电光蓝） |
| 次级按钮（幽灵） | 高 `44–48dp` | `12dp` | `#151E2C` | `1dp #27354A` | `text.primary`，等宽 | `ripple #2694A3B8` |
| 顶栏"充值 ↗"胶囊 | 高 `34dp`，左右 `12dp` | `10dp` | `#132136` | `1dp #28426B` | `#4D8EFF`，`12.5sp` 粗体等宽 | `ripple #334D8EFF` |
| 磨砂图标按钮 | 同图标按钮 | `12dp` | `#2BFFFFFF` | `1dp #3DFFFFFF` | 图标 | `ripple #33FFFFFF` |
| 浅色图标按钮 | 同图标按钮 | `12dp` | `#E5ECF5` | `1dp #CDD9E7` | 浅色图标 | `ripple #264D8EFF` |

> **刷新图标动效**：仅旋转内部 `20dp` 图标（0→360°，900ms 线性无限循环），按钮背景与描边保持静止，且图标旋转必须约束在按钮内边距内，不能裁切。

### 5.2 Chip / 分段选择器

| 状态 | 高度 | 圆角 | 背景 | 描边 | 文字 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| 选中 | `36–38dp` | `10dp` | `#1B2D4B` | `1dp #4D8EFF` | `#F4F7FB`，`12.5sp` 粗体等宽 |
| 未选中 | `36–38dp` | `10dp` | `#080C12` | `1dp #1F2B3D` | `#94A3B8`，`12.5sp` 等宽 |

间距：相邻 Chip `8dp`；分段选择器可等宽（`layout_weight=1`）。

### 5.3 输入框

- 高 `44–48dp`，圆角 `12dp`，背景 `#080C12`，描边 `1dp #1F2B3D`。
- 等宽字体，`text.primary`；占位文字 `text.muted`；可搭配内嵌"粘贴"图标按钮。

### 5.4 状态点（Status Dot）

- 实心圆，直径 `7–8dp`，无描边无发光。
- 颜色：同步中 `#4D8EFF`、正常 `#22C55E`、低余额 `#F59E0B`、错误 `#EF4444`、空闲 `#64748B`。

### 5.5 分隔线与网格线

| 元素 | 颜色 | 线宽 | 样式 |
| :--- | :--- | :--- | :--- |
| 卡片内分隔线（暗色） | `#1C2636` | `1dp` | 实线 |
| 卡片内分隔线（浅色） | `#D8E1EC` | `1dp` | 实线 |
| 卡片内分隔线（磨砂） | `#2EFFFFFF` | `1dp` | 实线 |
| 图表中线网格 | `#1A2434` | `1dp` | 虚线 `4dp / 4dp` |
| 图表基线 | `#202D40` | `1dp` | 实线 |

---

## 6. 图表规范（7 日小型柱状图）

### 6.1 小组件 / 预览 Bitmap 柱状图

- 7 个 slot 等宽排列；每根柱宽 = `slotW × 0.54`；柱圆角 = `barW × 0.35`（限制在 4–10px）。
- 左右留白 `4px`，顶部 `8%` 高度，底部 `7%` 高度；基线贯穿整个宽度，位于柱底。
- 柱高按 `value / maxValue` 映射并 clamp 到 `[0.16, 1.0]`；最小可见高度 `16%` 高度。
- **今日柱**（最右）：垂直渐变，暗色 `#60A5FA → #2563EB`，浅色 `#3B82F6 → #1D4ED8`，圆角完整。
- **历史柱**：纯色（见主题表）。
- **无数据 slot**：画一个扁平占位柱（今日 `11%` 高、历史 `9%` 高，圆角减半）。
- 数据回退顺序：每日 Token → 每日消费 → 极简占位，保证空数据时卡片依然有秩序感。
- 建议输出尺寸：2×2 → `420×96px`；4×1 → `246×72px`；4×2 → `348×102px`（高 DPI Bitmap）。

### 6.2 App 内自绘消费柱状图（Canvas View）

| 元素 | 规范 |
| :--- | :--- |
| 图区边距 | 水平 `4dp`；顶部 `18dp`；底部 `22dp` |
| 中线 | 50% 高度，虚线 `4dp/4dp`，`1dp #1A2434` |
| 基线 | 底部，`1dp #202D40` |
| 柱宽 | `slotW × 0.44`，限制 `10–24dp`；圆角 `5dp` |
| 历史柱 | `#2D415E` |
| 空柱 | 扁平 `3dp`，`#1A2332` |
| 今日柱 | 垂直渐变 `#60A5FA → #2563EB` |
| 数值标签 | 仅今日与峰值；`10sp monospace`，今日 `#60A5FA` 粗体，峰值 `#94A3B8`；金额紧凑格式：≥100 取整、≥10 一位小数、其余两位小数 |
| 日期标签 | `10.5sp monospace` 居中，底部 `4dp`；普通 `#64748B`，今日 `#E2E8F0` 粗体 |

---

## 7. 字体与排版

| 层级 | 字体 | 字号 | 字重 | 字距 | 颜色 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| 页面主标题 `DEEPSEEK` | monospace | `16sp` | Bold | `0.14em` | `text.primary` |
| 页面副标 `/ BALANCE` | monospace | `13.5sp` | Regular | `0.08em` | `text.muted` |
| 区块标题（如 DEEPSEEK 用量统计） | monospace | `12.5sp` | Bold | `0.10em` | `text.secondary` |
| 余额主数字（2×2 / 4×1 / 4×2） | monospace | 34 / 28 / 40sp（自动缩放） | Bold | `-0.03em` / `-0.02em` | `text.primary`（随余额状态变色） |
| 货币符号 | monospace | 18 / 16 / 22sp | Bold | 默认 | `text.symbol` |
| 品牌小标 | monospace | 11.5 / 10.5 / 12sp | Bold | `0.06–0.08em` | `text.secondary` |
| 页脚指标 / 状态文字 | monospace | `11.5sp` | Regular | 默认 | `text.secondary` / 状态色 |
| 小标签（今日 Token 等） | monospace | `10.5sp` | Bold | 默认 | `#4D8EFF`（有数据时） |
| 状态标签 TAG | monospace | `11sp` | Bold | `0.06em` | 状态色 |

**排版规则**

- 所有数字与英文统一 `monospace`；中文标签同样使用等宽字族以保持终端感。
- 小号标题/品牌字用**宽字距**（0.06–0.14em）拉出呼吸感；大号数字用**负字距**收紧，形成紧凑的"读数"质感。
- 始终设置 `includeFontPadding=false`，并配合固定高度（如 40dp/48dp）+ `gravity=bottom` 做基线对齐。
- 大号金额开启自动缩放（`autoSizeTextType=uniform`，步进 `1sp`），避免余额位数变多时换行。

---

## 8. 间距与圆角速查

**圆角**

| 值 | 使用位置 |
| :--- | :--- |
| `22dp` | 小组件 / 预览卡片 |
| `20dp` | 预览舞台 |
| `18dp` | 页面内面板 |
| `12dp` | 按钮、输入框、图标按钮 |
| `10dp` | Chip、分段选择器、顶栏胶囊 |

**间距**

| 场景 | 值 |
| :--- | :--- |
| 页面左右边距 | `18dp` |
| 页面顶部 / 底部 | `20dp` / `34dp` |
| 区块之间 | `12–16dp` |
| 面板内边距 | `18dp` |
| 卡片内部元素纵向间距 | `2–6dp` |
| 卡片内水平元素间距 | `3–8dp` |
| Chip 之间 | `8dp` |
| 按钮组之间 | `8–10dp` |

**图标**

- 线性图标，`20dp` 画布、`24×24` viewport、`strokeWidth 1.9–2.1`、`strokeLineCap/Join = round`。
- 默认图标色 `#CBD5E1`（暗色）/ `#475569`（浅色）；同步中切换为 `#4D8EFF` 的激活态图标。

---

## 9. 动效与交互

| 场景 | 规范 |
| :--- | :--- |
| 同步中刷新图标 | 仅图标匀速旋转，`900ms / 圈`，`LinearInterpolator`，无限循环；背景静止 |
| 按钮点击 | Ripple 扩散，色值见按钮表（电光蓝 15–20% 透明度） |
| 状态切换 | 即时切换颜色/文案，不做花哨过渡 |
| 同步反馈 | 状态点变蓝 + 刷新图标变蓝并旋转 + 页脚文案变为"同步中…" / `SYNCING` |

---

## 10. 可直接复制的 Token

### 10.1 CSS Variables

```css
:root {
  /* Canvas & surfaces */
  --ds-bg-canvas: #070A0F;
  --ds-bg-card-start: #101621;
  --ds-bg-card-end: #0B0F17;
  --ds-bg-panel: #0D121B;
  --ds-bg-recessed: #080C12;
  --ds-bg-btn-surface: #151E2C;

  /* Lines */
  --ds-border-hairline: #1F2B3D;
  --ds-border-subtle: #27354A;
  --ds-divider-dark: #1C2636;
  --ds-divider-light: #D8E1EC;

  /* Accent & status */
  --ds-accent: #4D8EFF;
  --ds-accent-dim: #1B2D4B;
  --ds-accent-bright: #60A5FA;
  --ds-accent-deep: #2563EB;
  --ds-ok: #22C55E;
  --ds-warn: #F59E0B;
  --ds-warn-text: #FBBF24;
  --ds-err: #EF4444;
  --ds-idle: #64748B;

  /* Text (dark) */
  --ds-text-primary: #F4F7FB;
  --ds-text-secondary: #94A3B8;
  --ds-text-muted: #667892;
  --ds-text-symbol: #7285A0;

  /* Geometry */
  --ds-radius-card: 22px;
  --ds-radius-stage: 20px;
  --ds-radius-panel: 18px;
  --ds-radius-control: 12px;
  --ds-radius-chip: 10px;

  /* Type */
  --ds-font-mono: ui-monospace, "JetBrains Mono", "SFMono-Regular", Menlo, Consolas, monospace;

  /* Card recipe */
  --ds-card-bg: linear-gradient(135deg, var(--ds-bg-card-start), var(--ds-bg-card-end));
  --ds-card-border: 1px solid var(--ds-border-hairline);
  --ds-card-shadow: none;
}

.ds-card {
  background: var(--ds-card-bg);
  border: var(--ds-card-border);
  border-radius: var(--ds-radius-card);
  box-shadow: var(--ds-card-shadow);
  padding: 12px 13px 12px 14px;
  font-family: var(--ds-font-mono);
  color: var(--ds-text-primary);
}

.ds-card--frosted {
  background: linear-gradient(135deg, rgba(12, 19, 32, 0.65), rgba(19, 29, 46, 0.55));
  border-color: rgba(203, 213, 225, 0.25);
  backdrop-filter: blur(16px);
}

.ds-card--light {
  background: linear-gradient(135deg, #F8FAFC, #EDF2F8);
  border-color: #D4DEE9;
  color: #0F172A;
}

.ds-icon-btn {
  width: 34px;
  height: 34px;
  border-radius: 12px;
  background: var(--ds-bg-btn-surface);
  border: 1px solid #26354B;
  display: inline-grid;
  place-items: center;
}

.ds-chip {
  height: 38px;
  border-radius: 10px;
  border: 1px solid var(--ds-border-hairline);
  background: var(--ds-bg-recessed);
  color: var(--ds-text-secondary);
}

.ds-chip[aria-selected="true"] {
  background: var(--ds-accent-dim);
  border-color: var(--ds-accent);
  color: var(--ds-text-primary);
  font-weight: 700;
}
```

### 10.2 Android 颜色资源

```xml
<resources>
    <color name="bg_canvas">#070A0F</color>
    <color name="bg_card_start">#101621</color>
    <color name="bg_card_end">#0B0F17</color>
    <color name="bg_panel">#0D121B</color>
    <color name="bg_recessed">#080C12</color>
    <color name="bg_btn_surface">#151E2C</color>
    <color name="border_hairline">#1F2B3D</color>
    <color name="border_subtle">#27354A</color>

    <color name="accent_blue">#4D8EFF</color>
    <color name="accent_blue_dim">#1B2D4B</color>
    <color name="status_ok">#22C55E</color>
    <color name="status_warn">#F59E0B</color>
    <color name="status_err">#EF4444</color>
    <color name="status_idle">#64748B</color>

    <color name="text_primary">#F4F7FB</color>
    <color name="text_secondary">#94A3B8</color>
    <color name="text_muted">#667892</color>
    <color name="text_symbol">#7285A0</color>
</resources>
```

### 10.3 卡片背景 Drawable（Obsidian，带描边）

```xml
<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">
    <gradient android:angle="315" android:startColor="#101621" android:endColor="#0B0F17" />
    <corners android:radius="22dp" />
    <stroke android:width="1dp" android:color="#1F2B3D" />
</shape>
```

---

## 11. 复用检查清单（Checklist）

- [ ] 背景是冷调深黑，而不是纯灰黑；卡片靠渐变 + 1dp 描边区分层级，没有阴影。
- [ ] 卡片圆角 22dp，内边距约 12–14dp（紧凑卡）/ 18dp（面板）。
- [ ] 整个界面最多只出现一种强调色（电光蓝），只用于主操作、选中态和"今日"。
- [ ] 所有数字、标签使用等宽字体；小标签宽字距，大数字负字距。
- [ ] 状态点 7–8dp 实心圆，不发光。
- [ ] 图表：历史柱低饱和，今日柱蓝色渐变；空数据有占位柱而不是留白。
- [ ] 动效只保留刷新图标的匀速旋转，且不裁切、背景不旋转。
- [ ] 浅色 / 磨砂 / 纯黑主题只是替换背景、描边、图标和文字色阶，布局与尺寸完全一致。
