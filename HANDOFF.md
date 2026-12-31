# TodoForce 交接文档（新 AI Agent 请先读我）

> **v2.6 已完成**：见根目录 `HANDOFF-v2.6.md`（安装签名 v1/v2/v3 修复 + 高耗电显式确认 + 省电保留动效 + iOS Snappy 动效整改，2026-12-31）；代码在 `release/v2.6`，versionName 2.6 / versionCode 9，全量单测 238 项通过，签名 APK 已构建（与 v2.4 不兼容，需先卸载旧版）。
> v2.5 记录见 `HANDOFF-v2.5.md`（提醒准时性诊断/修复 + 动效降级修复）；代码在 `release/v2.5`，versionName 2.5 / versionCode 8，全量单测 223 项通过。
> 用途：把项目现状、规格约束、构建/发布方法、踩过的坑一次性交接给下一位开发者 / AI Agent。
> 写于 2026-12-31，对应分支 `release/v2.4`，tag `v2.4.0`，提交 `6a9cfd3`。
> 最新代码在 **`release/v2.4`**；`main` 只是 V1.0 基线（冻结，不含 V2.x 代码）。

---

## 0. 先看这三件事

1. **最新代码在 `release/v2.4` 分支 / `v2.4.0` tag**，不要从 `main` 开始（`main` 是 V1.0 基线）。
2. **用户用真机测试并给反馈，我们按反馈修 Bug 后发新版本**；不要自己扩范围加功能。
3. **先可靠性、后视觉**：任何改动不得影响 Alarm / PendingIntent / 强提醒 / 前台服务 / Room 写入。

---

## 1. 项目与用户目标

- 产品：**TodoForce**，待办 + 强提醒 Android App（方案 B UI），核心卖点是「到点必弹全屏关铃页」。
- 用户设备：**vivo S7**（Android 10，无 GMS，强提醒主战场）+ **Lenovo Y900 13 寸平板**（≥840dp 左右分栏）。
- 工作方式：实现 → 全量单测 → 构建签名 APK → 用户真机测 → 给文字 / 录音转写反馈 → 按「现象→根因→修复→验收」修 → 发新版本。
- 回复与文档语言：**中文**；代码注释也用中文。
- 用户很在意**版本隔离**：每个版本独立 `release/vX.Y` 分支 + `vX.Y.0` tag，旧分支/tag 一律冻结。
- 仓库：`https://github.com/WFY-1-BYO/TodoForce`（已 public；默认分支 `main` = V1.0 基线；`origin` remote 内嵌 PAT，注意不要回显 token）。

技术栈：Kotlin 2.0.21 / Jetpack Compose(Material3) / MVVM + Repository / Room / DataStore / Coroutines+Flow / minSdk 29 / targetSdk 34 / 包名 `com.todoforce.app`。

---

## 2. 当前状态（v2.4，已发布）

| 分支 / tag | 内容 | 状态 |
| --- | --- | --- |
| `main` + `v1.0.0` | V1.0 基线 | 冻结 |
| `release/v1.1` + `v1.1.0` | F1–F14 真机反馈修复 | 冻结 |
| `release/v1.2` + `v1.2.0` | G1–G5 二次反馈修复 | 冻结 |
| `release/v2.1` + `v2.1.0` | H1–H3 遗留修复 + N1–N5 新功能 | 冻结 |
| `release/v2.2` + `v2.2.0` | J1–J8（V2.1 真机反馈修复） | 冻结 |
| `release/v2.3` + `v2.3.0` | K1–K8（V2.2 真机反馈修复） | 冻结 |
| `release/v2.4` + `v2.4.0`（HEAD `6a9cfd3`） | 交互动效层（三段转场 + 三个微动效 + 降级）+ V2.3 最终反馈的 Bug-1/Bug-2 补丁 | **当前最新，已发布** |

- 版本：`versionName = 2.4` / `versionCode = 7`（`app/build.gradle.kts`）。
- 全量单测：**173 项通过，0 失败**。
- 签名 APK：`/workspace/TodoForce-v2.4-release.apk`（与 `dist/` 下同名，约 64MB，签名证书 SHA-256 `ef148bd6…`）。
- GitHub Release：https://github.com/WFY-1-BYO/TodoForce/releases/tag/v2.4.0
  - 资产：https://github.com/WFY-1-BYO/TodoForce/releases/download/v2.4.0/TodoForce-v2.4-release.apk
- 历史 Release 含 `TodoForce-产品建议报告-v2.3.pdf`（v2.3.0 资产）；工作区根目录还有一个未入库的同名 PDF（`TodoForce-产品建议报告-v2.3.pdf`），不要误提交。

### V2.4 交付内容

**交互动效层（本轮核心）**

| 编号 | 内容 | 实现要点 |
| --- | --- | --- |
| M1 | 底部 4 Tab = 抽纸上推 | `spring(1.0, 560)`；`translationY = p * H`、顶部 22dp 圆角 + 投影；scrim `0.12 * (1 - p)`，旧页不位移；任意位置下拉跟手，`p > 0.26` 或速度 `> 0.35/s` 关闭否则弹回；中途改目标保留当前 value/velocity，内容 110ms `Crossfade`；提交后同步已提交 Tab |
| M2 | 倒数日徽章 = 翻转放大 | `spring(0.8, 320)`；34dp 徽章飞行放大到 96dp 大圆、`rotationY = 180 + 180m`；起终点坐标由 `boundsInRoot()` 与布局回调实时获取；起点抽象为 `MotionCircleNode`；返回反向 spring |
| M3 | 导入页 = 右侧推入 | `spring(1.0, 650)`；导入页 `translationX = q * W`、底页 `-0.083 * W * (1 - q)`、scrim `0.12 * (1 - q)`；左缘 26dp 热区右滑返回，`q > 0.34` 或速度 `> 0.35/s` 关闭；「← 返回」反向退出 |
| M4 | 三个控件微动效 | 勾选完成 150ms（标题置灰 + 计数 `Crossfade`）；删除待办 180ms 右滑淡出后再 `onDelete`；日历展开/收起 180ms 高度动画并同步按钮文案 |
| M5 | 降级策略 | 省电模式 / `isLowRamDevice` / 系统动画缩放为 0 / 应用内「减少动效」任一命中 → `spring(1.0, 4200)` ≈150ms 纯淡入；取消 3D 翻转、旧页位移与压暗、手势跟手，改为点击返回；设置页有「减少动效」开关（DataStore `reduce_motion`） |
| M6 | 提醒可靠性补丁（V2.3 Bug-1） | `MissedRecallGate`：App 启动先 `scanMissed()` 再 `rescheduleAll()` 重建全部待触发闹钟并补发错过提醒；`AndroidAlarmGateway`：精确闹钟不可用时 `setExactAndAllowWhileIdle` 兜底；设置页新增「省电 / 超级省电模式」状态项，未加白名单且省电时明确提示可能漏响 |
| M7 | 沉浸模式可读性（V2.3 Bug-2） | `FocusScreen` 保持纯黑底，窗口最低亮度 `0.01 → 0.18`，倒计时字重 `Thin → Light`；耗电无法等同真正熄屏（屏幕仍需点亮显示倒计时） |

**V2.3（K1–K10，已在 `release/v2.3` / v2.3.0 发布）**

- K1 同 Wi-Fi 互传：UDP 多播 `224.0.0.167` + 广播 + 同网段 /24 HTTP 扫描 + 手动 IP。
- K2 MCP 4 步接入向导（大按钮分步、复制端点/配置 JSON、本机测试连接）。
- K3 外部 AI 服务商：DeepSeek / GPT / Claude / 通义千问 / 硅基流动 / Kimi / 智谱 / 自定义；支持 Anthropic Messages API。
- K4 AI 整理入口全宽主按钮 + 配置后 OCR 自动整理。
- K5 本地 OCR 清洗：表头/元信息/复选框/时间规范化，过滤单字碎片。
- K6 事件类型 6→4：待办 / 倒数日 / 生日 / 纪念日，旧 SCHEDULE/COURSE 归并为待办。
- K7 沉浸省电（V2.4 已把亮度从 0.01 调到 0.18 修可读性）。
- K8 耳机单路响铃：`RingRoute.headphoneDevice()` + `MediaPlayer.setPreferredDevice`。
- K9 平板 UI 改造：**未做，留到下一版**（参考 Things 3 / Todoist / TickTick / Google Calendar / Apple Reminders，见 DEV_PROGRESS.md「V2.4 平板 UI 方向」）。
- K10 上市差距分析：仅文档（DEV_PROGRESS.md 与 v2.3 PDF）。

---

## 3. 动效层规格与红线（SDD 约束，后续改动必须遵守）

- **不复制「不背单词」界面**：它只是动效手法参考，不能复制配色、Tab 结构、词书页、个人主页。
- **保持现有 UI 与布局**：Color.kt（Cream `#F7F5F1` / CardWhite `#FFFFFF` / Ink `#2B2B2B` / InkSoft `#8A8A8A` / Teal `#6E8B8C` / Coral `#D98C7A` / LineSoft `#E7E3DC` / ChipBg `#F1EEE8`）、SoftCard 16dp 圆角 + 1dp 边框、WeekStrip 周条、底部 4 Tab（今日/日历/倒计时/设置）、全屏导入页、深色倒计时页、倒数日圆形徽章。不做视觉改版、不做平板工作台改版。
- **只动画 transform 与 opacity**：`Modifier.graphicsLayer { translationX/Y, scaleX/Y, rotationY, alpha }`；禁止 width/height/padding/offset 布局动画（日历展开/收起是规格明确要求的 180ms 高度动画），禁止 blur、着色器背景、长 stagger、粒子、视差、无限呼吸。
- **转场容器单层 graphicsLayer**，进度读取放在 `graphicsLayer`/`derivedStateOf` 里，内容只在提交时切换。
- **动效参数不得进入 Alarm/PendingIntent/Room 写入路径**；不改 `AlarmScheduler` / `BootReceiver` / 数据库层（V2.3 Bug-1 必要补丁除外：只改 `MissedRecallGate` / `AndroidAlarmGateway`）。
- **统一弹簧模型**：`spring(dampingRatio, stiffness)`；进度语义：抽纸/右推 `1 = 未展开/关闭，0 = 完全铺满/打开`；翻转 `0 = 起点，1 = 展开`；中途改目标只改 target 与初速度，不重置 x。
- **验收口径**：三段转场时长 300–420ms；Tab 任意互切均上推、连点不重播/不叠层/不黑屏；下拉与左缘右滑跟手、快甩慢放不同、可弹回/关闭；徽章翻转无跳变可逆；四种降级条件均走约 150ms 纯淡入；现有 UI 逐屏一致；原 163 项单测保持全绿并新增转场单测（当前共 173 项）。
- **降级判定**：`PowerManager.isPowerSaveMode`、`ActivityManager.isLowRamDevice`、`Settings.Global.ANIMATOR_DURATION_SCALE == 0`、应用内「减少动效」开关，四者取或。

---

## 4. 构建环境（每次 Shell 都要显式 export）

```bash
export JAVA_HOME=/root/.local/share/mise/installs/java/17.0.21.1+2
export ANDROID_HOME=/workspace/.toolchain/android-sdk
export GRADLE_USER_HOME=/workspace/.gradle-home
export ROBOLECTRIC_DEPS_DIR=/workspace/.toolchain/robolectric-deps
export PATH="$JAVA_HOME/bin:$PATH"
```

系统有 `gradle`（8.14.9）与 `./gradlew`，两者都可用。`.toolchain/`、`.gradle-home/`、`.uploads/`、`*.apk`、`dist/`、`.logs/` 均被 `.gitignore` 忽略。

### ⚠️ 内存坑（非常重要）

机器只有 **4GB 内存**。`gradle.properties` 默认 `-Xmx3072m` 再加 Kotlin 编译 daemon 容易吃干内存，表现为 `compileDebugUnitTestKotlin` 卡住十几分钟没输出（不是死锁，是内存不够硬撑）。

稳定可用的全量单测命令：

```bash
cd /workspace && gradle testDebugUnitTest --offline --console=plain --no-parallel \
  -Dorg.gradle.jvmargs="-Xmx1536m -XX:MaxMetaspaceSize=512m" \
  -Pkotlin.compiler.execution.strategy=in-process > /tmp/t.log 2>&1; echo exit=$?
```

### ⚠️ Robolectric 依赖与超时坑（本轮刚踩过）

- Robolectric 每次新测试 JVM 都会从 Maven Central 下载 `android-all-instrumented-14-robolectric-10818077-i6.jar`（约 144MB）；反复下载会被 Maven Central 限流（HTTP 429），导致测试卡住 / 已有测试因超时偶发失败（例如 `SettingsViewModelTest.confirmAutostart persists to preferences` 的 5s 超时）。
- **必须设置 `ROBOLECTRIC_DEPS_DIR=/workspace/.toolchain/robolectric-deps`**（该目录已放好 144MB 的 jar，不入库）。`app/build.gradle.kts` 会读取该环境变量并配置 `robolectric.offline=true`。
- 若目录丢失，可从阿里云镜像下载：
  `https://maven.aliyun.com/repository/public/org/robolectric/android-all-instrumented/14-robolectric-10818077-i6/android-all-instrumented-14-robolectric-10818077-i6.jar`

### ⚠️ 命令执行的坑

- 不要给 gradle 加 `| grep` / `| tail` 管道（会块缓冲导致工具误判超时）；改成 `> /tmp/x.log 2>&1` 再单独读日志。
- 卡住时先 `pkill -f GradleDaemon; pkill -f KotlinCompileDaemon` 再重跑。
- 首次引入新依赖时不要加 `--offline`。

### 签名与发布

```bash
BT=$ANDROID_HOME/build-tools/34.0.0
cd /workspace && gradle assembleRelease --offline --console=plain --no-parallel \
  -Dorg.gradle.jvmargs="-Xmx1536m -XX:MaxMetaspaceSize=512m" -Pkotlin.compiler.execution.strategy=in-process
$BT/zipalign -p -f 4 app/build/outputs/apk/release/app-release-unsigned.apk dist/aligned.apk
$BT/apksigner sign --ks .toolchain/todoforce-release.jks --ks-pass pass:todoforce \
  --key-pass pass:todoforce --ks-key-alias todoforce --out dist/TodoForce-vX.Y-release.apk dist/aligned.apk
$BT/apksigner verify --print-certs dist/TodoForce-vX.Y-release.apk
$BT/aapt2 dump badging dist/TodoForce-vX.Y-release.apk | grep -E "^package|application-label"
cp dist/TodoForce-vX.Y-release.apk /workspace/
```

- Keystore：`/workspace/.toolchain/todoforce-release.jks`（alias / storepass / keypass 均为 `todoforce`）；与 V2.2/V2.3 同签名，可直接覆盖安装。
- GitHub Release 上传：从 `git remote get-url origin` 提取 PAT（格式 `x-access-token:<PAT>@github.com`，**取冒号后的 PAT**，用 `Authorization: Bearer <PAT>`；不要回显 token）。创建 Release 用 `POST /repos/WFY-1-BYO/TodoForce/releases`，上传资产用返回的 `upload_url`（`Content-Type: application/vnd.android.package-archive`）。V2.4 的发布脚本可参考本次操作方式（python `urllib` + `json`）。
- 本环境**没有 adb / 模拟器 / 真机**，无法截图、录 GIF、测真机时长与到点响铃；汇报时必须明确说明，不能假定通过。

---

## 5. 关键文件地图

```
app/src/main/java/com/todoforce/app/
├── MainActivity.kt / TodoForceApp.kt        # 入口；TodoForceApp.onCreate 调 MissedRecallGate
├── alarm/                                   # 强提醒链路
│   ├── AndroidAlarmGateway.kt               # setAlarmClock，失败回退 setExactAndAllowWhileIdle / setAndAllowWhileIdle
│   ├── AlarmReceiver.kt / BootReceiver.kt   # 到点广播 / 开机·时间变更·覆盖安装重排
│   ├── MissedRecallGate.kt                  # V2.4：启动 scanMissed + rescheduleAll（清后台后重建闹钟）
│   ├── ReminderService.kt / ReminderActivity.kt / ReminderNotifier.kt
│   ├── ReminderLauncher.kt / ReminderOverlay.kt / RingtoneStore.kt
├── data/
│   ├── local/AppDatabase.kt / Daos.kt       # Room v2；改模型记得写 Migration
│   ├── model/Models.kt                      # TodoItem / RepeatRule / AlarmState 等
│   ├── prefs/SettingsRepository.kt          # DataStore：ai*/customOffsets/customRingtoneName/reduceMotion
│   └── repository/                          # TodoRepository / ReminderCoordinator / FocusRepository
├── di/AppContainer.kt                       # 轻量手工依赖注入
├── domain/
│   ├── alarm/ReminderPlanner.kt / RingRoute.kt
│   ├── focus/FocusTimer.kt
│   ├── importfile/                          # ImportFileGuard / LooseTextCleaner / TodoImportParser
│   ├── nlp/QuickAddParser.kt
│   ├── ocr/OcrEngine.kt / OcrAiEnhancer.kt  # ML Kit 中文 OCR / 外部 AI（OpenAI 兼容 + Anthropic）
│   └── time/AppClock.kt / TimeInputModel.kt
├── net/                                     # LanSyncHost / LocalHttpServer / McpProtocol / PeerSync
│   └── SyncCodec / SyncDiscovery / ShareService / TodoApi
├── ui/
│   ├── AppRoot.kt                           # 主壳：4 Tab、抽纸/右推/翻转转场状态机、返回拦截、各弹窗
│   ├── motion/MotionSpec.kt                 # LocalMotionSpec / 标准与降级参数 / 四条件 OR 判定 / MotionCircleNode
│   ├── motion/SpringProgressState.kt        # Animatable 状态机 + 初速度传递 + 可中断
│   ├── motion/MotionGestures.kt             # 下拉跟手 / 左缘 26dp 热区
│   ├── today/TodayScreen.kt                 # 今日页（卡片、倒数日徽章、微动效、日历展开）
│   ├── today/CountdownDetailScreen.kt       # 倒数日详情页（96dp 大圆目标）
│   ├── focus/FocusScreen.kt                 # 深色沉浸倒计时（亮度 0.18、Light 字重）
│   ├── importscreen/ImportScreen.kt / ImportViewModel.kt
│   ├── newtodo/NewTodoDialog.kt / quickadd/QuickAddDialog.kt
│   ├── settings/SettingsScreen.kt / SettingsViewModel.kt
│   ├── calendar/ / components/Calendar.kt / reminder/ReminderScreen.kt / theme/
├── util/DateFormats.kt / LunarCalendar.kt
└── widget/TodayWidgetProvider.kt / WidgetData.kt
```

测试：`app/src/test/java/com/todoforce/app/**`（26 个测试文件，共 173 项）。重点：`ui/motion/MotionSpecTest`、`ui/AppRootMotionTest`、`ui/today/CountdownDetailScreenTest`、`ui/TodayScreenTest`、`ui/settings/SettingsScreenTest`、`ReminderPlannerTest`、`QuickAddParserTest`、`McpProtocolTest`、`PeerSyncTest`、`LooseTextCleaner` 相关测试。

资源：`res/layout/widget_today.xml`、`widget_row.xml`；`res/xml/widget_today_info.xml`、`file_paths.xml`。

---

## 6. 已知限制与坑（新对话务必知道）

1. **Robolectric 不能用 Dialog + TextField 做 UI 测试**：会触发 infinite composition loop / AppNotIdleException；测内容组件，不测 `AlertDialog` 里的输入框。
2. **Robolectric 触摸点击转场后的 Tab 不可靠**：`AppRootMotionTest` 只做初始渲染冒烟（4 Tab 与导入入口存在）；`performClick()` 在动画变换后命中不稳定，用语义 `OnClick` 或测子组件。
3. **Android 10+ 后台禁止 startActivity**：所以强提醒靠「广播直启 + 重试 + 悬浮窗」三件套；`fullScreenIntent` 只在锁屏/息屏自动展开，亮屏后台不保证。
4. **悬浮窗必须用户手动授权**（`Settings.canDrawOverlays`），代码只能引导。
5. **超级省电/强杀会清掉 AlarmManager 闹钟**：V2.4 已在 App 启动时 `rescheduleAll()` 重建，并在设置页提示省电模式风险；但仍依赖用户加入电池优化白名单，无法绕过系统限制。
6. **APK 约 64MB**：ML Kit 中文模型 bundled（为无 GMS 的 vivo 兜底）；如需瘦身可换 GMS 按需下载版本或 ABI 拆分，但会影响无 GMS 设备。
7. **`ReminderOverlay`、`OcrEngine`、`ShareService`、`TodayWidgetProvider` 没有单测**（依赖系统能力），只能真机验证；逻辑已抽成纯函数。
8. **外部 AI 未在真实 Key 下验证**（仅编译与降级保护）；Claude 走 Anthropic Messages API。
9. **MCP 是 JSON-RPC over POST 最小实现**，无 SSE / streamable HTTP / session；只认 SSE 的客户端可能连不上。
10. **校园 Wi-Fi AP 隔离无法绕过**：多播/广播会被丢弃，需手动输入 IP 或开热点。
11. **本地 OCR 断句仍不理想**：K5 已过滤表头/碎片，但清晰图片仍可能断句错误；接 API Key 的 AI 识别是主力路径。用户已接受「本地 OCR 暂不深优化，但别把碎字当独立代办」。
12. **沉浸模式耗电**：纯黑 + 最低亮度 0.18 只能降低 OLED 耗电，屏幕仍需点亮显示倒计时，无法达到真正熄屏功耗；如要接近熄屏需改为息屏计时（仅声音/震动），用户表示做不到可接受但需说明。
13. **未联网 / 音频本地**：用户记录为现状、非必改（联网搜索音频留作后续）。
14. **Room schema 版本 2**；改模型要写 Migration，否则老数据崩溃。
15. **没有 CI**：每次发版靠本地全量单测 + `assembleRelease`。
16. **v2.4 动效真机验证项尚未完成**：三段转场时长/手感、连点不叠层、左缘返回、翻转连续性、降级 150ms 淡入、强提醒到点响铃，均需真机确认。

---

## 7. 下一步候选（按优先级）

1. **先拿真机反馈**：v2.4 动效手感/时长、Bug-1 到点提醒在超级省电与强杀后的表现、Bug-2 沉浸亮度与可读性、设置页省电提示是否清楚。
2. **K9 平板 UI 改造（用户明确说 V2.4 之后做）**：
   - 参考：Things 3、Todoist、TickTick、Google Calendar、Apple Reminders。
   - 今日页平板横屏：左侧月历常驻 + 右侧今日清单（可 2 列网格，最小 320dp）；页边距 32–48dp，卡片间距 20–24dp，内容最大宽度约 720–960dp。
   - 导入页：左「大号拖放/选择区 + 缩略图」右「6 列草稿表」；导入入口放大并移到顶部工具栏或右下扩展 FAB，不再放左下角小按钮。
   - 排版：大屏标题 28–32sp、正文 14–16sp、可点击区域 ≥48dp；横竖屏自适应。
   - 注意：本轮用户明确「不做平板工作台改版」，做 K9 前先与用户确认范围。
3. **Bug-1 深化（如需）**：超级省电下若用户拒绝白名单，可考虑引导通知 / 开机自启 / 厂商白名单步骤；补充「错过提醒」通知文案。
4. **Bug-2 深化（如需）**：评估「息屏计时」开关（仅震动/响铃提示）以真正接近熄屏功耗，但会看不到倒计时，需用户确认。
5. **本地 OCR 断句**：继续优化碎片合并（当前已过滤单字/表头），保持「AI 识别为主力」。
6. **上市级差距清单**（见 `DEV_PROGRESS.md` 第 0.4 节「与上市级 App 差距分析」）：账号云同步、隐私合规、MCP/局域网鉴权、崩溃监控、CI/CD、商业化等，仅路线参考，用户未要求实现。
7. **工程优化**：APK 体积、Room 迁移测试、UI 自动化、深色模式/无障碍回归。

---

## 8. 协作约定（照做能少踩坑）

- 每项任务：实现 → 全量单测全绿 → 更新 `DEV_PROGRESS.md` 对应表格 → 单独 commit（中文、`feat/fix/chore` 前缀，正文写清现象/原因/改法）→ push。
- 新增版本：从上一个 release 分支拉新分支（如 `release/v2.5`），旧分支/tag 一律不动；同步 `versionName/versionCode`、`README.md`「版本隔离」表、`DEV_PROGRESS.md`。
- 提交前确认 `git status`：不要提交 `.apk`、`dist/`、`.logs/`、`.uploads/`、`*.jks`、`*.idsig`、工作区里的 PDF 与 Robolectric 缓存。
- 不擅自扩大范围：用户明确说过「不要给太多选项」「你以为的常用值是错的」；涉及默认值/预设项宁少勿多，让用户自己加。
- 汇报时：无法验证的项明确说明原因，不要假定通过；给出可下载的签名 APK 与 Release 链接。
