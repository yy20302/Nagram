# Liquid Glass 主题（iOS 27 风格）

主题级改造：用 Telegram/Nagram 现有主题机制 + 少量集中的代码改动，
把界面做成 iOS 27「液体玻璃」风格——半透明玻璃面、iOS 系统配色、
大圆角气泡与弹窗、胶囊输入栏。上游已有的 blur3 液体玻璃组件
（`org.telegram.ui.Components.blur3`，含折射 shader 与玻璃描边）
继续负责菜单、浮层等表面的真实模糊/折射，本主题为其提供配色。

## 主题文件

- `TMessagesProj/src/main/assets/liquidglass.attheme` — 浅色版
  （基于 Day 主题，335 个颜色键）
- `TMessagesProj/src/main/assets/liquidglass_dark.attheme` — 深色版
  （基于 Night 主题，557 个颜色键）

配色要点（浅色 / 深色）：

- 强调色 iOS 蓝 `#007AFF` / `#0A84FF`，开关绿 `#34C759` / `#30D158`
- 页面底 `#F2F2F7` / 纯黑，卡片白 / `#1C1C1E`
- 顶栏、聊天顶栏、输入栏、表情面板为半透明玻璃面
  （约 72%–75% 不透明度，配合系统模糊时呈毛玻璃感）
- 收到气泡白色微透 / `#2C2C2E`，发出气泡 iOS 蓝（iMessage 风格）
- 弹窗、菜单背景约 87% 不透明度的玻璃面，分隔线为 iOS 发丝线色
- 聊天壁纸底色改为浅蓝灰 / 深蓝黑，衬托玻璃层

## 代码改动

| 文件 | 改动 |
|---|---|
| `org/telegram/ui/ActionBar/Theme.java` | 注册 `Liquid Glass` / `Liquid Glass Dark` 两个内置主题；设为新安装的默认日间/夜间主题（原 Blue / Dark Blue 保留可选）；`isDark()` 识别新主题名 |
| `org/telegram/messenger/SharedConfig.java` | 消息气泡默认圆角 17 → 22dp（可在设置里改，已有用户保留自己的设置） |
| `org/telegram/ui/ActionBar/AlertDialog.java` | 弹窗圆角 20/12 → 28dp，原生背景模糊半径 50 → 80 |
| `org/telegram/ui/Components/ChatActivityEnterView.java` | 输入栏胶囊圆角 19 → 24dp |

未改品牌名与图标（自用）；如需分发，按 `BRANDING.md` 换品牌资产。

## 怎么切换

- 新安装：默认就是 Liquid Glass（日间）/ Liquid Glass Dark（夜间自动切换）。
- 已有数据：设置 → 外观（Appearance）→ 主题列表里选
  `Liquid Glass` 或 `Liquid Glass Dark`；夜间主题在同一页单独设置。
- 气泡圆角：设置里原有「气泡圆角」选项仍可调，默认已改为 22。

## 已知限制

- 这是主题级改造，不是逐界面重构：导航结构、滑动返回、动效仍是
  Telegram 安卓版的，不会变成 iOS 的交互模型。
- 顶栏/输入栏的半透明是主题色 alpha；真实背景模糊只在上游已接入
  blur3 的表面（菜单、浮层、弹窗等）生效，其余表面为半透明平涂，
  在复杂壁纸上可能透出底色——这是液体玻璃的预期效果，但文字对比度
  依赖壁纸，建议用浅色/深色纯净壁纸。
- 发出气泡改为 iOS 蓝实色（微透），与 Telegram 默认浅蓝气泡不同；
  不喜欢可在主题编辑器里改 `chat_outBubble`。
- 编译环境：需要 JDK 17、Android SDK platform 36、build-tools 36.0.0、
  NDK 27.2.12479018、cmake 3.22.1（见仓库 `Dockerfile`）。
  `TELEGRAM_APP_ID` / `TELEGRAM_APP_HASH` 未配置时使用仓库内置占位值，
  自用可登录，分发前应换成自己在 my.telegram.org 申请的。
