# TodoForce DEV_PROGRESS

> 待办 + 强提醒 Android Demo（方案B UI）
> Kotlin 2.0.21 · Jetpack Compose(Material3) · MVVM + Repository · Room · DataStore · Coroutines/Flow
> minSdk 29（Android 10，覆盖 vivo S7） · targetSdk 34 · 包名 `com.todoforce.app`
> 设备适配：Lenovo Y900 13 平板（≥840dp 左窄导航 + 左右分栏） / vivo S7（强提醒端，后台保活重点）

**版本隔离**：`main` / tag `v1.0.0` = V1.0 基线；`release/v1.1` + `v1.1.0`、`release/v1.2` + `v1.2.0`、`release/v2.1` + `v2.1.0`、`release/v2.2` + `v2.2.0`、`release/v2.3` + `v2.3.0` 全部冻结；V2.4 在 `release/v2.4`、V2.5 在 `release/v2.5`；V2.6 全部工作在 `release/v2.6`。

## 0.7 V2.6 安装签名修复 + 后台高耗电确认 + iOS Snappy 动效整改（2026-12-31）

分支：`release/v2.6`（从 `release/v2.5` 拉出）；版本 `2.6` / versionCode `9`。详见 `HANDOFF-v2.6.md`。

### 一、反馈问题修复

| 问题 | 根因 | 修复 |
| --- | --- | --- |
| vivo 安装失败「安装包缺乏开发者证书 / 软件包似乎无效」 | v2.5 APK 只带 v3 签名（v1/v2 为 false），vivo 安装器检测读不到开发者证书 | `app/build.gradle.kts` 的 release `signingConfigs` 显式开启 `v1 + v2 + v3`，同一 keystore；`apksigner verify --min-sdk-version 21 --max-sdk-version 34` 三方案均 true |
| 没点允许但 App 显示后台高耗电「已开启」 | 离开系统页 `ON_RESUME` 即自动 `confirmBackendHighPower()` | 删除自动确认；高耗电引导弹窗新增「我已允许」（`guide_confirm_high_power`）显式确认；未确认文案改为「尚未确认…」 |
| 省电/超级省电模式降级动效（反馈：优美动效是必要的） | `MotionPolicy` 将 `isPowerSaveMode` 计入降级原因 | 移除 `POWER_SAVE` 降级原因，省电/超级省电保留完整动效；保留应用内开关、低内存、系统动画缩放为 0 |

### 二、V2.6 iOS Snappy 动效整改

| 场景 | 参数 | 实现 |
| --- | --- | --- |
| Dock 四按钮切换 | 340ms ζ0.85 stiffness 366；按下反馈除外 | 新 `DockBar`：`#E4ECE8` 胶囊高 30/圆角 15/宽=项宽−16，`translateX` 弹簧；新图标 scale 0.90→1（峰值≤1.01），旧图标回 1；颜色 clamp 插值；可打断；reduced 立即到位 |
| 顶部「新建 / 导入」 | 按下 80ms 线性到 0.93；松手 220ms ζ0.85 stiffness 873 | `PillAction` 共用 press 进度：按钮 0.93、亮度 0.92、`＋/↓` rotate 0→90°、scale 1→1.14；导入补 ↓ 图标 |
| 新建事件规划面板 | 进入 500ms ζ0.85 stiffness 169；退出 280ms ζ0.90 stiffness 539；错峰 60ms | `NewTodoDialog` 改为底部弹出：translateY 100%→0 + 遮罩 0→0.34（clamp）；4 行内容 + 保存按 60ms 错峰上浮 12dp 淡入；取消/遮罩/保存走退出弹簧 |
| 公共 token | 单一来源 | `ui/motion/SnappyMotion.kt` `SnappyTokens`；三处共用 |

### 三、验收

- 全量单测：**238 项通过 / 0 失败**（v2.5 基线 223 + 新增 15；`MotionSpecTest`/`MotionPolicyTest` 中省电降级断言按 V2.6 需求更新）。
- 构建：release APK 签名 v1/v2/v3 全部通过，versionCode 9 / versionName 2.6。
- 真机验收（动效时长/手感/颜色/黑帧、vivo 安装与高耗电系统页）：**需真机验证**（无 adb/模拟器）。

---

## 0.6 V2.5 提醒准时性 + 动效降级修复（2026-12-31）

分支：`release/v2.5`（从 `release/v2.4` 拉出）；版本 `2.5` / versionCode `8`。

### 一、问题 A：提醒延迟

| ID | 内容 | 实现与位置 |
| --- | --- | --- |
| 可观测性 | `AlarmTrace` 环形 50 条（DataStore JSON）+ 设置页「提醒诊断」卡 + logcat `TodoForceAlarm` | `alarm/AlarmTrace.kt`、`SettingsViewModel/SettingsScreen`、`AndroidAlarmGateway/Receiver/Service/MissedRecallGate/BootReceiver` |
| F1 | 先响铃后落库：同步启动服务/全屏页，再 IO 协程写库 | `alarm/AlarmFireHandler.kt`、`AlarmReceiver.kt` |
| F2 | 差量重排 + 全链路 Mutex；now ±2s 触发窗口不碰 | `ReminderCoordinator.kt` |
| F3 | `isOverdue` 严格早于；仅触发窗口内 SCHEDULED 视为在响，陈旧记录按丢失补响 | `ReminderPlanner.kt`、`ReminderCoordinator.kt` |
| F4a | 进程内动态监听退出省电/解锁，节流 60s | `alarm/SelfHeal.kt`、`ReconcileThrottle.kt`、`TodoForceApp.kt` |
| F4b | JobScheduler 15 分钟周期对账，仅「有 PENDING 且无 SCHEDULED」时重排 | `alarm/ReconcileJobService.kt`、`ReconcileDecision.kt`、`AndroidManifest.xml` |
| F5 | vivo 后台高耗电引导（第 8 项，共 9 项，手动确认） | `SettingsRepository`、`SettingsViewModel/Screen`、`AppRoot` |

### 二、问题 B：动效

| ID | 内容 | 实现 |
| --- | --- | --- |
| B1 | 降级不叠页 | `AppRoot.kt` 降级且存在覆盖页时隐藏基础页；`Crossfade` 降级 `tween(0)` |
| B2 | 黑帧 | sheet / 导入容器加不透明背景 |
| B3 | 圆角残留 | `p==0` 时 `clip=false`、`shadowElevation=0` |
| B4 | 提交后可拖 | `enabled = !reduced && !sheetCommitted` |
| B5 | 删除位移 | `TodayScreen.kt` 96px → `96.dp.toPx()` |
| B6 | 降级原因可见 | `MotionReason` / `MotionDecision` / `rememberMotionDecision`；设置页显示「当前：标准 / 降级（原因：…）」 |
| B7 | 行为单测 | `MotionPolicyTest` 等 7 个测试类 |

### 三、验收结果

- 全量单测：**223 项通过 / 0 失败**（基线 173 + 新增 50；未删除或改弱旧断言）。
- 构建：`assembleRelease` 成功，使用新 keystore（`/workspace/.toolchain/todoforce-release.jks`，别名 `todoforce`）签名；**与 v2.4 不同签名，覆盖安装前需先卸载旧版**。
- 真机验收（A-1~A-9 / B1–B7 渲染）：**需真机验证**（本环境无 adb/模拟器，未标记通过）。

---

## 0.5 V2.4 交互动效层 + V2.3 最终反馈补丁（2026-12-31）

分支：`release/v2.4`（从 `release/v2.3` 拉出）；版本 `2.4` / versionCode `7`。

### 一、动效规格与实现

| ID | 内容 | 参数 | 实现与位置 |
| --- | --- | --- | --- |
| M1 | 底部 4 Tab 抽纸上推 | `spring(1.0, 560)` | `AppRoot.kt`：`sheetProgress` 单状态机；新页 `translationY = p*H` + 顶部 22dp 圆角 + 投影；scrim `0.12*(1-p)`；任意位置下拉跟手，`p>0.26` 或 `v>0.35/s` 关闭；中途改目标保留 value/velocity，内容 110ms `Crossfade`；已提交 Tab 同步 `tab`，连续切换不退化 |
| M2 | 倒数日圆徽章翻转放大 | `spring(0.8, 320)` | `CountdownDetailScreen.kt` + `AppRoot.kt` 共享圆飞行层：34dp→96dp 连续缩放、`rotationY 180+180m`、坐标实时取起点 `MotionCircleNode` 与目标大圆 `Rect`；返回反向 spring |
| M3 | 导入页右侧推入 | `spring(1.0, 650)` | `AppRoot.kt`：`pushProgress`；导入页 `translationX = q*W`、底页 `-0.083*W*(1-q)`、scrim `0.12*(1-q)`；左缘 26dp 热区右滑，`q>0.34` 或 `v>0.35/s` 关闭；「← 返回」反向退出 |
| M4 | 三个控件微动效 | 150 / 180 / 180ms | `TodayScreen.kt`：勾选标题颜色 `animateColorAsState(150ms)` + 计数 `Crossfade`；删除 `Animatable` 右滑淡出 180ms 后再 `onDelete`；日历展开/收起 `AnimatedContent` 180ms 高度动画并同步按钮文案 |
| M5 | 降级策略 | `spring(1.0, 4200)` ≈163ms | `MotionSpec.kt`：`MotionPolicy.shouldReduce` 四条件取或；降级下三段转场统一纯淡入、无 3D 翻转/位移/压暗/手势；设置页新增「减少动效」开关并持久化 |
| M6 | 提醒可靠性补丁（Bug-1） | — | `MissedRecallGate.kt`：启动时 `scanMissed()` + `rescheduleAll()` 重建全部待触发闹钟；`AndroidAlarmGateway.kt`：精确闹钟不可用时 `setExactAndAllowWhileIdle` 兜底；`SettingsViewModel.kt`：新增「省电 / 超级省电模式」项，未加白名单且省电时明确提示 |
| M7 | 沉浸模式可读性（Bug-2） | — | `FocusScreen.kt`：保持纯黑底，窗口最低亮度 `0.01 → 0.18`，倒计时字重 `Thin → Light`；省电诉求说明：屏幕仍需点亮以显示倒计时，耗电无法等同真正熄屏，但纯黑 + 低亮度已显著降低 OLED 耗电 |

### 二、新增/改动文件

- 新增：`ui/motion/MotionSpec.kt`、`ui/motion/SpringProgressState.kt`、`ui/motion/MotionGestures.kt`、`ui/today/CountdownDetailScreen.kt`
- 新增测试：`ui/motion/MotionSpecTest.kt`、`ui/today/CountdownDetailScreenTest.kt`、`ui/AppRootMotionTest.kt`
- 改动：`ui/AppRoot.kt`、`ui/today/TodayScreen.kt`、`ui/focus/FocusScreen.kt`、`ui/settings/SettingsScreen.kt`、`ui/settings/SettingsViewModel.kt`、`data/prefs/SettingsRepository.kt`、`alarm/MissedRecallGate.kt`、`alarm/AndroidAlarmGateway.kt`、`TodoForceApp.kt`、`app/build.gradle.kts`
- 未改动：`AlarmScheduler` / `BootReceiver` / Room 数据库层 / 主题色与卡片样式 / 页面结构

### 三、验收结果

1. **时长与渲染**：Compose `FloatSpringSpec.getDurationNanos` 估算 sheet ≈348ms、push ≈330ms、flip ≈411ms（`MotionSpecTest` 断言均在 300–420ms）；渲染只使用 `graphicsLayer` 的 translation/scale/rotation/alpha，无 width/height/offset 布局动画（日历展开为规格明确要求）。真机实测时长无法验证（无真机/模拟器）。
2. **Tab 互切**：代码路径统一走 `selectTab` 上推；中途改目标只更新 target 与初速度，`Crossfade` 110ms；`AppRootMotionTest` 验证壳层 4 Tab 正常渲染。真机连点不叠层/不黑屏无法验证。
3. **手势**：`verticalDragProgress` / `edgeSwipeBack` 使用 `VelocityTracker`，松手速度作为初速度传入 `dragEnd`，阈值 0.26/0.34/0.35；`MotionSpecTest` 覆盖阈值判定。真机跟手与快甩手感无法验证。
4. **翻转无跳变/可逆**：起终点坐标由 `boundsInRoot()` 与布局回调实时获取，飞行层只动 transform/alpha；`CountdownDetailScreenTest` + `TodayScreenTest.countdownBadgeClickReportsRectForFlipTransition` 覆盖。真机连续放大效果无法验证。
5. **降级**：`MotionPolicy.shouldReduce` 四条件取或，`MotionSpecTest` 覆盖四种输入；降级参数 120–200ms 断言通过。设置页开关由 `SettingsScreenTest.reduceMotionSwitchInvokesToggle` 覆盖。
6. **UI 一致性**：未改 `Color.kt`、SoftCard、WeekStrip、底部 4 Tab、导入页、倒计时页结构；`TodayScreenTest` / `SettingsScreenTest` 回归通过。逐屏截图对比无法提供（无真机/模拟器）。
7. **测试**：全量 **173 项通过**（0 失败）；新增转场/降级/详情页/开关测试。强提醒到点响铃需真机验证，本轮未改 `AlarmScheduler` / `BootReceiver` / `ReminderService` 响铃链路。

### 四、限制说明

- 环境无 adb / 模拟器 / 真机，无法提供截图、GIF、真机时长与到点响铃实测；以上均为单测、Compose 弹簧估算与代码检查结果。
- Robolectric 依赖已缓存至 `/workspace/.toolchain/robolectric-deps`（`.toolchain/` 已被 `.gitignore` 忽略），通过 `ROBOLECTRIC_DEPS_DIR` 指定可避免重复下载导致的超时。
- 沉浸模式耗电：纯黑 + 低亮度可降低 OLED 耗电，但屏幕保持点亮显示倒计时，无法达到真正熄屏的功耗；若要接近熄屏需改为息屏计时（仅震动/声音提示），本轮未做。

---

## 0.4 V2.3 反馈修复清单（V2.2 真机测试，2026-12-29）

分支：`release/v2.3`（从 `release/v2.2` 拉出）。
反馈来源：用户两份元宝录音转写（`325ac8d6-...`、`c7975fca-...`）+ `v2.2测试图片.pdf`（10 张手机截图 + 5 张 13 寸平板截图）。

### 原始反馈要点（保留原话）

1. 「一开始我的手机和平板都处于 wifi 环境下，连着同一个学校的 wifi。点数据传输，它说找不到。后面手机开热点、平板连热点才成功。连接在同一个 WiFi 情况下也可以互传，像 LocalSend 一样。」
2. 「MCP 服务这里直接提供了端点，但怎么配置 MCP 只给了文字描述，很不清晰。我懒得看，最好一键跳转，一步一步指导。」
3. 「外部 AI 这里我已经配置了 DeepSeek API key，但它似乎理解错了。我说的常用模型是类似于 DeepSeek、GPT、还有 Claude 这种的。」
4. 「AI 整理成规范 6 列（可选）不是按钮样式，很关键却看着不舒服；配置好之后最好自动整理。」
5. 「OCR 识别有限，我给的 PDF 里实测图片肯定算清晰，但识别有误，而且对 todo 的理解有很大偏差（把标题、表头、日期姓名学号当成待办）。」
6. 「新建事件类型太多了，提醒/日程/课程表现形式相同，合并成一个；保留倒数日、生日、纪念日。」
7. 「打开全黑沉浸式时，希望耗电接近正常熄屏；尽量做，做不到也没办法。」
8. 「他提醒时的音乐（尽管戴了耳机）不会只在耳机里放出；如果戴了耳机，会让耳机和手机同时播放声音，这多余了。」
9. 「平板 13 寸较大，内容感觉挤在一部分，导入按钮在左下角很小很丑；不着急，上网找成功 reference，V2.4 再改，这次只提建议。」
10. 「想一下 TodoForce 离上市级（数百万人用）App 还差什么，给出意见。」

### 修复对照

| ID | 反馈 | 根因 | 修复方案 | 验收 |
| --- | --- | --- | --- | --- |
| K1 | 同一校园 Wi-Fi 找不到设备 | V2.2 发现只依赖 UDP 广播（255.255.255.255），校园 Wi-Fi 常跨 /24 且禁广播；仅 /24 扫描也扫不到其它网段 | ① `SyncDiscovery` 改为 `MulticastSocket`，同时监听 UDP 广播 + 多播组 `224.0.0.167:8766`（LocalSend 同类做法）② `PeerSync` 同时向广播地址与多播组发探测 ③ 保留同网段 /24 HTTP 扫描兜底 ④ 新增「手动输入 IP」（支持 `ip` / `ip:port` / `http://ip:port`）⑤ 失败提示说明校园网可能禁止设备互访，可开热点或手动 IP | 同一 Wi-Fi 下优先多播发现；被 AP 隔离时可用手动 IP 或热点；热点场景保持可用 |
| K2 | MCP 接入只有文字，看不懂 | MCP 卡片只有一段技术说明与端点，用户不知道下一步点哪 | 重写为 **4 步接入向导**（大按钮/大字号）：① 确认服务 + 一键开启后台常驻 ② 复制端点 ③ 选择客户端（通用 / DeepSeek / WorkBuddy / Harness）+ 复制配置 JSON + 尝试打开客户端 ④ 本机测试连接并显示结果；保留「开始接入向导」「复制端点」入口 | 点「开始接入向导」按 1/4→4/4 逐步完成；最后一步可测试本机 MCP initialize |
| K3 | 外部 AI 配置理解偏差，缺少 Claude | V2.2 下拉标签叫「接口地址」，用户预期选 DeepSeek / GPT / Claude 这类模型服务商；且只有 OpenAI 兼容协议 | ① 标签改为「模型服务商」并明确文案「常用模型：DeepSeek / GPT / Claude…」② 新增 `Claude（Anthropic）` 服务商及模型列表 ③ `OcrAiEnhancer` 自动识别 Anthropic 端点/模型，走 `/v1/messages` + `x-api-key` + `anthropic-version` ④ 保留自定义 OpenAI 兼容接口 | 设置页可选 DeepSeek / GPT / Claude 等；Claude key 可直接用于 AI 整理 |
| K4 | AI 整理入口不显眼，配置后不自动整理 | 入口是 `TextButton` 小字；OCR 后需手动点；配置状态不回显 | ① 改为全宽主色 `Button`（未配置时显示「配置外部 AI（让整理更准）」跳设置）② 按钮下方显示当前已配置模型 ③ OCR 识别完成后若已配置外部 AI，自动调用一次整理并提示「✓ 已自动用外部 AI 整理」；失败保留本地结果并提示可重试 | 配置 AI 后相册识别自动整理；AI 按钮为全宽主按钮且状态可见 |
| K5 | 清晰图片 OCR 仍有误、把表头/碎片当待办 | OCR 把标题「学生待办清单」、表头「日期/姓名/学号」、复选框「口/白」、时间「10、40」原样输出；宽松解析逐行成待办 | ① `LooseTextCleaner` 新增表头/元信息过滤（待办清单、日期/姓名/学号≥2 项、开头单字碎片）② 剥离复选框/项目符号/序号，且带符号的行不参与 OCR 合行 ③ OCR 时间「10、40」规范为 `10:40` ④ 全角冒号支持 ⑤ 外部 AI prompt 增加忽略表头、去复选框、修正时间与明显 OCR 错字的要求 ⑥ 已配置 AI 时 OCR 后自动整理 | 测试截图 OCR 文本清洗后只剩「高等数学课 10:40」「跑步3km」「食堂午饭 +午休 20 分钟」；AI 整理输出规范 6 列 |
| K6 | 新建事件类型过多 | 6 个分类中提醒/日程/课程表现完全一致 | 新建/编辑弹窗只保留 4 类：待办 / 倒数日 / 生日 / 纪念日；历史 SCHEDULE/COURSE 数据打开编辑时归并为「待办」 | 新建弹窗只见 4 个分类；旧数据仍可正常编辑 |
| K7 | 全黑沉浸模式耗电希望接近熄屏 | 页面虽纯黑但仍以系统亮度常亮，OLED 发光与背光耗电 | 进入沉浸倒计时将窗口亮度压到最低 `0.01f`，退出恢复系统自动亮度；保持纯黑背景 + 隐藏系统栏 | 沉浸页明显变暗省电；退出后亮度恢复正常（真正息屏需隐藏计时，本次不做） |
| K8 | 戴耳机时耳机与手机外放同时响 | 仅切 `USAGE_MEDIA/STREAM_MUSIC`，部分机型（vivo 双路音频/蓝牙）仍同时走外放 | `RingRoute.headphoneDevice()` 找到当前耳机输出；`ReminderService` 创建 `MediaPlayer` 时 `setPreferredDevice(耳机)` 强制单路输出；自定义铃声、默认铃声与试听保持一致 | 戴有线/蓝牙耳机响铃只从耳机出声；拔耳机自动恢复外放 |
| K9 | 13 寸平板内容挤、导入按钮左下角很小很丑 | 平板沿用手机单列布局，宽度利用率低，入口按钮尺寸/位置未针对大屏设计 | **留到 V2.4**：本次仅输出 reference 与改造建议（见下方 V2.4 平板 UI 方向），不改代码 | V2.4 验收 |
| K10 | 距上市级 App 的差距 | 当前为本地优先 Demo，缺云端/账号、合规、监控等 | 本次仅输出差距分析与优先级建议（见下方「与上市级 App 差距分析」），不实施 | 作为后续路线参考 |

### 执行记录（分支 `release/v2.3`）

| ID | 状态 | 说明与验证 |
| --- | --- | --- |
| K1 | ✅ | 多播 `224.0.0.167` + 广播 + /24 扫描 + 手动 IP；`PeerSyncTest` 覆盖手动地址解析；失败文案更新 |
| K2 | ✅ | `McpWizardDialog` 4 步向导 + `testMcpConnection`；`SettingsScreenTest.mcpWizardGuidesStepByStep` 验证步骤切换 |
| K3 | ✅ | 设置页新增 GPT/Claude 等服务商与模型；`OcrAiEnhancer` 支持 Anthropic Messages API |
| K4 | ✅ | 导入页 AI 区改为全宽主按钮/配置按钮；OCR 后自动 AI 整理 + 状态提示 |
| K5 | ✅ | `LooseTextCleaner` 表头/元信息/复选框/时间清洗 + 不合行规则；新增 OCR 截图单测 2 项；AI prompt 强化 |
| K6 | ✅ | 新建弹窗 4 分类；`normalizeCategory` 兼容旧数据 |
| K7 | ✅ | `FocusScreen` 最低亮度 `0.01f` + 退出恢复；纯黑/隐藏系统栏保持 |
| K8 | ✅ | `RingRoute.headphoneDevice` + `ReminderService` / `RingtoneStore` `setPreferredDevice` 单路输出 |
| K9 | ⏳ | 仅建议，V2.4 实施 |
| K10 | ✅ | 仅分析，记录于下方 |

### 技术约束与已知影响

- 校园/公共 Wi-Fi 的 **AP 隔离** 无法由 App 绕过（LocalSend 同样受限）；此时多播/广播也会被丢弃，需要手动输入 IP（同网段且允许互访）或改开热点。
- 本地 OCR 仍为 ML Kit 中文模型（离线）；印刷体/表格/反光/手写仍可能出错，已通过表头过滤 + AI 自动整理 + 原图对照 + 草稿可编辑兜底，不能保证 100% 自动正确。
- 沉浸模式“接近熄屏”通过纯黑 + 最低亮度实现；系统仍保持屏幕点亮以显示倒计时，未实现真正熄屏计时（会看不到剩余时间）。
- 耳机单路输出使用 `MediaPlayer.setPreferredDevice`；极少数机型/系统双路音频开关可能仍优先系统策略，如遇问题可在系统「声音/双路音频」中关闭。
- 签名继续使用 V2.2 的 `/workspace/.toolchain/todoforce-release.jks`，V2.2 → V2.3 可直接覆盖安装。

### V2.4 平板 UI 方向（参考建议，尚未实施）

- **参考对象**：Things 3（iPad 侧栏 + 大留白画布 + 右下角新建）、Todoist（自适应双栏/看板）、TickTick（日历与清单三栏）、Google Calendar 平板（月历 + 日程双栏）、Apple Reminders（侧栏 + 列表 + 详情）。
- **布局**：用 `WindowSizeClass`/`NavigationSuiteScaffold` 区分手机与 ≥840dp 平板；平板采用「左侧窄导航栏 + 中间列表 + 右侧详情/日历」双栏或三栏，内容最大宽度限制（约 720–960dp）或按 12 栏栅格铺开，页边距 32–48dp，卡片间距 20–24dp。
- **今日页**：平板横屏时左侧月历常驻、右侧今日清单；清单卡片可 2 列网格（`LazyVerticalGrid` 自适应最小 320dp），避免全部挤在左半边。
- **导入页**：改为左「大号拖放/选择区 + 缩略图」右「6 列草稿表」并排；导入入口按钮放大并移到顶部工具栏/右下角扩展 FAB，不再放左下角小按钮；底部操作栏固定「批量入库」。
- **排版**：大屏标题 28–32sp、正文 14–16sp、可点击区域 ≥48dp；横竖屏与折叠屏用自适应边距，避免手机布局直接拉伸。
- **待办**：补平板截图对照、Compose Preview 多尺寸验证与截图测试。

### 与上市级 App 差距分析（仅建议，V2.3 不实施）

1. **数据与账号体系**：目前仅本机 Room + 局域网互传，无账号/云同步/备份恢复/跨平台；上市级需可选加密云同步、冲突合并、导出导入（ICS/CSV/竞品迁移）与换机恢复。
2. **提醒可靠性合规**：强提醒高度依赖精确闹钟、全屏 Intent、悬浮窗、电池白名单与厂商自启动；Android 14+ 对全屏 Intent/FGS 类型限制更严，Google Play 对 `USE_EXACT_ALARM` 有品类限制，需按政策调整并做全厂商引导与降级策略（通知/常驻闹钟）。
3. **安全与隐私**：MCP/局域网 HTTP 目前无鉴权，同网段任何人可读写待办；上市前需配对码/Token、只读开关、限流；API key 应改用 Keystore/EncryptedSharedPreferences；补齐隐私政策、数据安全表单、权限说明与数据删除。
4. **质量与可观测性**：缺崩溃/ANR 监控、埋点（需 opt-in）、自动化 UI/性能测试、CI/CD、灰度发布与回滚；需覆盖时区/夏令时/闰年/农历、低内存、无障碍（TalkBack/大字体）、深色模式与多语言。
5. **体验完整度**：新手上手引导、空状态、撤销/回收站、模板/批量操作、桌面小组件完善、自然语言与 OCR 准确率、平板/折叠屏适配、触感与声音细节。
6. **AI 能力产品化**：当前“本地 OCR + 用户自备 API Key”门槛高；需可选内置 AI 配额/隐私模式、失败回退、结果可核对可撤销，并明确数据出境/第三方处理说明。
7. **商业化与运营**：定价/订阅（Play Billing）、客服与反馈渠道、更新日志、官网/帮助文档、ASO、留存机制与用户社区；同时保持“无广告/本地优先”的差异化定位。
8. **工程化**：模块化拆分、R8 混淆与体积优化、基线配置、依赖与 targetSdk 持续升级、发布签名与密钥托管、灾备与版本迁移测试。

---

## 0.3 V2.2 反馈修复清单（V2.1 真机测试，2026-12-29）

分支：`release/v2.2`（从 `release/v2.1` 拉出）。
反馈来源：用户元宝录音转写 + 测试截图 PDF（`v2.1 测试图片.pdf`，7 页）。

### 原始反馈要点（保留原话）

1. 「到点有震动、有铃声，但它没有跳转；只有原本在 App 界面时才能弹出来，退到主界面就不跳。只能下滑通知栏到这个界面才能关掉。」
2. 「它会先震动，铃声会往后拖个三四秒才出现（这个应该是 vivo 系统音乐有前奏）。我希望铃声可以自己上传一段 MP3，或者能搜索。」
3. 一句话添加输入「两分钟后，回到图书馆。」→ 解析成「标题=两分钟后，回到图书馆 / 日期=今天 / 时间=全天」，没有精确到时间点。
4. 「相册识别导入图片后，它没有把导入的图片显示出来，无法直观对比对错；照片识别结果完全错误；繁体字扫描问题很大。」
5. 「除了 API key，其他两个对话框都做成下滑式（下拉）吧，给几个常用 AI 选项同时支持自定义；接口地址默认 DeepSeek，也可自定义；设置好之后可以折叠。」
6. 「手机开热点，平板连热点，然后平板或手机打开 App 有一个键，点击之后通过热点数据互通，把另一端没有的数据同步过来，简洁可感知。」
7. 「这次测试为什么没看到 MCP 啊？局域网我看到啊。」
8. 「选择文件目前没有，粘贴文字我再去找一找。」

### 修复对照

| ID | 反馈 | 根因 | 修复方案 | 验收 |
| --- | --- | --- | --- | --- |
| J1 | 后台不跳全屏关铃页 | 悬浮窗兜底要等 0/1/5/15s 四次重试后再等 2s（约 23s）；用户等不到就拉通知栏关掉；通知本体还跳到首页 | ① 首次拉起后 **1.5s** 未见全屏页立即铺 `TYPE_APPLICATION_OVERLAY` 悬浮窗；重试改为 0/1/3/8s ② `ReminderActivity.onStart` / 服务检测到可见后自动收起悬浮窗 ③ 通知 `contentIntent` 改为直接进关铃页 ④ 「立即测试全屏提醒」前检查悬浮窗/全屏通知/精确闹钟并显示缺口警告 | 亮屏后台、锁屏、息屏到点 ≤2s 看到关铃界面；点通知本体直接进关铃页 |
| J2 | 铃声延迟 3–4 秒 / 想要自定义 MP3 | 系统闹铃有前奏；起始音量 0.25 渐强 9 次×1.2s 听起来更慢 | ① 设置页新增「提醒铃声」：可选 MP3/M4A/WAV 等音频，复制到私有目录后播放，支持试听/恢复默认 ② 起始音量 0.55、0.8s 一步渐强到 1.0 ③ 自定义铃声无前奏，立即出声 | 上传一段 MP3 后到点立即响；无自定义时回退系统闹铃 |
| J3 | 「两分钟后」没解析出时间 / 提醒不精确 | `QuickAddParser` 只有「N 天后」，没有「N 分钟后」；测试提醒用 HH:mm 落库，最多提前 59 秒触发 | ① 新增「N 分钟后 / N 小时后 / 半小时后」相对时间解析（支持跨天）② `ReminderPlanner` / `TimeInputModel` 支持可选秒 `HH:mm:ss` ③ 5 分钟测试提醒精确到秒落库 | 「两分钟后，回到图书馆」→ 今天当前+2 分钟；测试提醒误差 ≤1s |
| J4 | 相册识别不显示图片、无法对照；OCR 结果无法核对 | `ImportViewModel` 只保留文本，丢弃了已选图片 URI；OCR 直接用 `fromFilePath` 读原图 | ① `ImportUiState.ocrImages` 保留本次图片，导入卡片显示缩略图，点击可看大图对照 ② 原文折叠区改名为「查看/编辑识别原文」 ③ `OcrEngine` 改用 `ImageDecoder` 按 EXIF 正确旋转并限制最长边 1024–2400，减少大图/方向导致的识别错乱 ④ 识别失败提示「对照上方原图换更清晰照片」 | 相册选 1–3 张图后页面显示缩略图；点开可对照原图修改原文/草稿 |
| J5 | 外部 AI 配置体验差 / 关于版本号不对 | 三项都是纯文本框；关于页硬编码 v1.2 | ① 服务商/接口地址下拉：DeepSeek（默认）、OpenAI、通义千问、硅基流动、Kimi、智谱、自定义 ② 模型下拉随服务商联动，支持「自定义模型」 ③ 配置好后卡片自动折叠，点标题可展开修改 ④ 关于页版本号读取 `versionName` | 设置页 AI 卡片可折叠；服务商/模型可下拉选择；关于显示 v2.2 |
| J6 | 热点互传要输 IP/密码，希望一键同步 | V2.1 用 `startLocalOnlyHotspot` 自建热点并显示 SSID/密码/地址，平板需手动输地址；只有单向 HTTP 页面 | ① 去掉自建热点，直接用系统热点/同一 Wi-Fi ② `LanSyncHost` App 前台即启动 HTTP(8765)+UDP 发现应答(8766) ③ `PeerSync` 一键同步：UDP 广播发现 → 同网段 /24 HTTP 扫描兜底 → 全量快照按 id+updatedAt 双向合并（LWW），两端并集一致并重排闹钟 ④ 设置页大按钮「一键同步」+ 结果回显「已与 XX 同步：新增/更新 N 项」⑤ 修复 `LocalHttpServer` 按字符读 UTF-8 正文导致中文请求阻塞的问题 | 两台设备连同一热点，任一端点「一键同步」均能合并两端待办 |
| J7 | 找不到 MCP 入口 | MCP 端点只在「局域网互传 / MCP」卡片运行中显示，混在一起不显眼 | 拆出独立「MCP 服务（外部 AI 接入）」卡片：显示状态、端点、复制端点、可展开接入说明（POST /mcp、JSON-RPC 方法、两个工具、锁屏保活开关） | 设置页可直接看到 MCP 端点并复制 |
| J8 | 选择文件/粘贴文字入口不明显 | 按钮未占满宽度、文件选择只接受 `text/*`（`.todo` 可能不显示）；粘贴弹窗无剪贴板一键读入 | ① 四个入口按钮改为两行等宽 2×2 布局 ② 文件选择 MIME 增加 `application/octet-stream` ③ 粘贴弹窗新增「读取剪贴板」一键按钮 ④ 空态文案引导 | 四个入口在手机上完整显示；粘贴弹窗可一键读剪贴板 |

### 执行记录（分支 `release/v2.2`）

| ID | 状态 | 说明与验证 |
| --- | --- | --- |
| J1 | ✅ | 悬浮窗兜底提前到 1.5s；重试 0/1/3/8s；通知 contentIntent 进关铃页；测试前显示权限缺口警告 |
| J2 | ✅ | `RingtoneStore` + 设置页「提醒铃声」卡片（选择/试听/恢复默认）；`ReminderService` 优先播自定义铃声，起始音量 0.55 |
| J3 | ✅ | `QuickAddParser` 支持相对分钟/小时/半小时（含跨天）；`ReminderPlanner` 支持 `HH:mm:ss`；测试提醒精确到秒 |
| J4 | ✅ | 导入页保留并展示 OCR 图片缩略图 + 大图对照；原文可编辑；`OcrEngine` 用 `ImageDecoder` 统一方向与尺寸 |
| J5 | ✅ | 外部 AI 配置改为下拉 + 可折叠；关于页版本号动态读取 `versionName=2.2` |
| J6 | ✅ | 热点一键同步：UDP 发现 + HTTP 扫描 + 全量双向合并；设置页「一键同步」；修复 HTTP UTF-8 正文读取 |
| J7 | ✅ | 独立 MCP 卡片：端点/复制/接入说明；后台常驻开关保留 |
| J8 | ✅ | 导入四个入口等宽 2×2；选择文件支持 `application/octet-stream`；粘贴支持读取剪贴板 |

### 技术约束与已知影响

- 签名：当前工作区未保留 V2.1 的 `todoforce-release.jks`，V2.2 使用新生成的 release keystore；**与 V2.1 签名不同，安装前需先卸载旧版**（会清空本机测试数据）。如后续拿到旧 keystore 可重签覆盖安装。
- 互传：不再使用 `startLocalOnlyHotspot`，移除定位/附近 Wi-Fi 权限；新增 `CHANGE_WIFI_MULTICAST_STATE`（UDP 广播发现）。
- MCP/浏览器服务：App 前台自动就绪；锁屏后需要访问时在设置页打开「后台常驻互传」。
- 本地 OCR 仍为 ML Kit 中文模型（离线）；繁体/手写/反光/倾斜照片识别率有限，已在导入页提供原图对照 + 原文/草稿手工修正。

### V2.2 收尾

- 版本 2.2 / versionCode 5；全量单测 **156 项通过**；`assembleRelease` → zipalign → apksigner 签名；tag `v2.2.0` + GitHub Release（`TodoForce-v2.2-release.apk`）。

---

## 0.2 V2.1 建设清单（V1 收尾反馈 + V2 新功能，2026-12-29）

分支：`release/v2.1`（从 `release/v1.2` / tag `v1.2.0` 拉出）。
用户原话要点：
1. 到点「手机会发出铃声，但不会自动跳转到关铃声的界面」——最小闭环 Demo 已跑通，但全屏页没自动弹。
2. 「从屏幕左端往右滑，不管什么界面都能直接退出 App」→ 要求划一次弹窗提示、再划一次才退出。
3. 新建事项「选项太多了」：只保留最核心的自定义；提前量不要预设 5/15/30/60，改由用户自己加；循环频率要有自定义。
4. V1 系列结束，进入 V2 系列；V2.1 在原有基础上优化 + 丰富功能，做好版本隔离。
5. 范围确认（用户已选）：OCR 图片转待办、热点/局域网互传、桌面小组件、自然语言快速添加。
6. OCR 方案：**本地优先 + 可选外部 AI**（默认离线 ML Kit 中文识别，设置里可选填 API 走外部模型）。
7. 互传方案：**App 开热点 + 局域网直传**。
8. 追加：**提供 MCP 服务，让 DeepSeek / Harness / WorkBuddy 等外部 AI 能看到用户 todo**。

### 阶段一：V1 遗留修复（H1–H3）

| ID | 现象 | 根因 | 修复方案 | 验收 |
| --- | --- | --- | --- | --- |
| H1 | 到点只有铃声，不自动弹全屏关铃页 | `ReminderService.attemptFullScreen()` 只 `startActivity` 一次且失败仅打日志；Android 10+ 后台启动 Activity 被拦，`fullScreenIntent` 仅在锁屏/息屏时自动展开 | ① `AlarmReceiver` 直接拉起 `ReminderActivity`（不经服务）② 服务内 1s/5s/15s 重试，`ReminderSession.visible` 标记页面已在前台③ 悬浮窗（`TYPE_APPLICATION_OVERLAY`）兜底全屏层，带完成/稍后按钮④ 设置页把「后台弹出界面/悬浮窗」列为必开，增加「立即测试全屏提醒」 | 亮屏后台、锁屏、息屏三种状态到点 ≤5s 弹全屏；关掉悬浮窗时有明确引导 |
| H2 | 左滑/返回一次直接退出 App | 全局无 `BackHandler` | `AppRoot` 加返回拦截：非「今日」Tab 先回今日；在今日页第一次返回弹「再按一次退出」，2 秒内第二次才 `finish()` | 任意页面滑一次只提示，再滑一次才退出 |
| H3 | 新建事项选项过多 | 预设 0/5/15/30/60 + 6 个分类 + 4 种重复全平铺 | ① 提醒方式只留「任务发生时」+「自定义（分钟数）」② 新增「我的常用提前量」：用户可增删（DataStore 持久化，首次为空）③ 重复补自定义：每 N 天/周/月 + 星期多选 + 结束日期④ `ReminderPlanner` 支持 `RepeatType.CUSTOM` 生成下次实例 | 首装新建页不再出现 5/15/30/60；自定义提前量可保存复用；自定义重复能算出下次时间（单测） |

### 阶段二：V2.1 新功能（N1–N5）

| ID | 功能 | 方案 | 验收 |
| --- | --- | --- | --- |
| N1 | OCR 图片转待办 | CameraX/相册取图 → **ML Kit `text-recognition-chinese:16.0.0`（bundled，离线）** → 文本 → `LooseTextCleaner` 清洗 → 现有草稿核对入库；设置里可选填外部 AI（BaseURL/Key/Model，`HttpURLConnection` 实现，不新增依赖）做结构化增强 | 打印/手写清单拍照识别出 ≥1 条草稿；飞行模式下纯本地可用 |
| N2 | 局域网互传 + MCP | 前台服务内嵌极简 HTTP（`ServerSocket`，端口 8765）：`GET /api/todos`、`POST /api/todos`、`GET /`（网页版列表/新增）、`POST /mcp`（JSON-RPC：`initialize` / `tools/list` / `tools/call` → `list_todos`、`create_todo`）；`WifiManager.startLocalOnlyHotspot` 开热点并显示 SSID/密码/IP | 手机开热点，平板浏览器能看到待办并新增；`curl` 调 `/mcp` 的 `tools/list` 返回两个工具 |
| N3 | 桌面小组件 | `AppWidgetProvider` + `RemoteViews`（不引入 Glance）：今日待办最多 5 条 + 倒数日；点条目进 App，完成按钮走广播更新 Room 后 `notifyAppWidgetViewDataChanged` | 桌面添加后显示今日待办；勾选完成后小部件自动刷新 |
| N4 | 自然语言快速添加 | 纯规则解析器（相对日期：今天/明天/后天/周X/下周X；时间：下午3点/15:30/3点半；重复：每天/每周/每月；优先级：重要/紧急）→ 实时预览解析结果 → 一键生成待办；可选外部 AI 兜底 | 单测覆盖 ≥12 种句式并正确解析日期时间 |
| N5 | MCP 服务 | 与 N2 同一 HTTP 服务，暴露 MCP 工具供外部 AI 读取/创建待办；设置页给出「如何接入」说明与地址复制 | `initialize` + `tools/list` + `tools/call(list_todos)` 全链路可用 |

执行顺序：H1 → H2 → H3 → N3 → N4 → N1 → N2/N5（N2 与 N5 共用一套 HTTP 服务，一起做）。
每项：实现 → `./gradlew testDebugUnitTest` 全绿 → 单独 commit + push → 更新本节状态。

### 执行记录（分支 `release/v2.1`）

| ID | 状态 | 说明与验证 |
| --- | --- | --- |
| H1 | ✅ | `AlarmReceiver` 广播里直接 `ReminderLauncher.launch` 拉起全屏页；`ReminderService` 按 0/1/5/15s 重试，`ReminderSession.visible` 为 true 即停止；4 次仍不可见 → `ReminderOverlay` 悬浮窗兜底（完成 / 稍后10分 / 打开应用）；设置页把悬浮窗标为「必开」，新增「立即测试全屏提醒（3 秒后）」走真实闹钟广播链路 |
| H2 | ✅ | `AppRoot` 加 `BackHandler`：导入页先退出 → 非今日 Tab 回今日 → 今日页首次返回弹「再按一次退出」，在弹窗上再返回或点「退出」才 `finish()` |
| H3 | ✅ | 提醒方式只留「任务发生时」+ 用户自建常用提前量（DataStore `custom_offsets`，首装为空，可增删）；重复新增「自定义」：每隔 N 天/周/月 + 星期多选 + 结束日期，`RepeatRule.unit` 落库；`ReminderPlanner.nextOccurrence` 支持 CUSTOM 并新增 `describeRepeat` 中文预览 |
| N3 | ✅ | `TodayWidgetProvider` + `RemoteViews`（今日待办 ≤5 条 + 今日完成数 + 最近倒数日）；点标题进 App、点 ○ 走 `ACTION_TOGGLE` 广播完成并即时刷新；`WidgetData` 纯函数快照单测覆盖排序/上限/倒数日 |
| N4 | ✅ | `QuickAddParser` 纯规则中文解析（相对日期/周几/月日/N天后、上午下午点分/半刻/冒号、每天/每周一三五/每隔N天周月、提前N分钟、重要/不急），未给日期默认今天、时间已过顺延明天；今日页新增「一句话添加」入口 + 实时预览弹窗；18 条句式单测 |
| N1 | ✅ | 导入页新增「拍照识别 / 相册识别」：ML Kit `text-recognition-chinese:16.0.0`（bundled，离线，飞行模式可用）→ 文本 → 宽松模式自动断句清洗 → 草稿核对入库；相机走 FileProvider 缓存，相册走 Photo Picker，均无需存储/CAMERA 权限；可选外部 AI（OpenAI 兼容，`OcrAiEnhancer` + 设置页三项配置，Key 只存本机）把原文整理成规范 6 列 |
| N2 | ✅ | `ShareService`（前台服务，connectedDevice）+ `LocalHttpServer`（ServerSocket:8765）：`GET /` 浏览器版列表+新增表单、`GET/POST /api/todos`、`GET /health`；`startLocalOnlyHotspot` 自建热点并显示 SSID/密码/IP，无定位权限时降级为「共用当前 Wi-Fi」并提示；设置页可开启/关闭、复制地址 |
| N5 | ✅ | `McpProtocol` 纯逻辑 JSON-RPC：`initialize` / `tools/list`（list_todos、create_todo）/ `tools/call` / `ping`，通知类请求回 202；`POST /mcp` 暴露给 DeepSeek 等外部 AI；7 项单测覆盖协议方法、工具列表、读/建待办与错误码 |

### 技术约束与已知影响

- 新增依赖：`com.google.mlkit:text-recognition-chinese:16.0.0`（离线模型，APK 体积预计 +20~25MB）；构建首次需联网下载（当前环境已验证 Google Maven 可达 200）。
- 热点：普通 App 不能直接开系统热点，改用官方 `startLocalOnlyHotspot`（API 26+），需要 `ACCESS_FINE_LOCATION` / `ACCESS_WIFI_STATE` / `CHANGE_WIFI_STATE`（Android 13+ 加 `NEARBY_WIFI_DEVICES`）。
- 小组件用 `RemoteViews`（稳定、零新增依赖），不引入 Glance。
- 外部 AI 与 MCP 均为可选能力：默认关闭，配置后才启用；API Key 只存本机 DataStore，不上传。

### V2.1 收尾

- 版本 2.1 / versionCode 4；README + 本文件更新；全量测试 + signed APK；tag `v2.1.0` + GitHub Release（资产 `TodoForce-v2.1-release.apk`）。
- 已完成：全量单测 **148 项通过**；`assembleRelease` → zipalign → apksigner 签名，`aapt2` 校验 `versionCode=4 / versionName=2.1`。
- APK 体积说明：ML Kit 中文识别模型随包（bundled），安装包从 ~21MB 增至 **62MB**；换来的是 vivo 等无 GMS 设备上纯离线可用。若后续更在意体积，可改用按需下载的 `play-services-mlkit-text-recognition-chinese`（需要 GMS + 联网首次下载）。

---

## 0.1 V1.2 修复清单（V1.1 真机反馈，2026-12-28）

来源：用户整理的 V1.1 测试干净版转写 + AI 总结（元宝分享页链接已失效，正文由用户提供）。
分支：`release/v1.2`（从 `release/v1.1` 拉出）；`main` / `v1.0.0` / `release/v1.1` / tag `v1.1.0` 全部冻结。

### 原始反馈要点（保留原话，便于验收对照）

1. 新建事件：手动新建时「时间仍无法精确到具体时刻（如 18:30），只能到较粗的时间点」——本次最大问题；期望「明天下午 6 点半」能准点提醒。
2. 导入（OCR）：扫描件导入「已能自动断句」，但结果「不够简洁、不够明了」，需继续优化。
3. 草稿 / 搜索框：点开草稿区搜索输入框后，「输入框会直接抬升，遮住约 1/3 屏的视野」，只能先收起键盘才能看内容。
4. 日历：之前问题已修好，今天/明天待办都能正常看到（OK）。
5. 专注模式：自定义时长正常，1 分钟 / 30 秒可选可计时（OK）。
6. 设置与可靠性：电池优化跳转 OK；白名单「去设置」点后「只弹出中间界面，没有真正跳转到系统设置页」；自启动能跳转 vivo 自启动页，但「状态不实时更新」，需手动点刷新。

### 修复项

| ID | 现象 | 修复方案 | 验收标准 |
| --- | --- | --- | --- |
| G1 | 新建事件时间「只能到较粗的时间点」 | 改造时间输入为显式「时:分」双数字输入 + 分钟步进 + 常用时刻快捷项；新增「提醒预览：12月29日 18:30 提醒」文案；默认时间取当前整点后 30 分钟 | 可明确输入 18:30 并回显；预览文案与保存值一致；单测覆盖 18:30 的闹钟触发时刻 |
| G2 | OCR/扫描件导入结果不够简洁明了 | 宽松模式增加文本清洗：合并被 OCR 断开的行、去页眉页脚/页码/乱码符号、去项目符号与序号、压缩空白；预览只保留可读任务名 | 粘贴一段带断行/页码的扫描文本，草稿区行数与任务名干净可读；单测覆盖清洗规则 |
| G3 | 草稿区输入时键盘抬升遮挡约 1/3 屏 | 导入页与相关弹窗加 `imePadding`/`imeNestedScroll`，输入框进入可视区，内容可滚动不被遮挡 | 打开键盘后草稿表仍可滚动查看，输入框不被遮挡；Pad/手机均验证 |
| G4 | 白名单「去设置」只弹说明、未跳转系统页 | 去掉 `resolveActivity` 预检（Android 11+ 包可见性会误判为 null），改为直接 `startActivity` 并捕获 `ActivityNotFoundException` 逐个回退；说明弹窗按钮改为「去系统设置」 | 每项权限点击后：说明 → 确认 → 真实打开对应系统页；无处理器时给出明确提示 |
| G5 | 自启动等状态不实时更新，需手动刷新 | 页面 `ON_RESUME` 自动刷新权限状态；厂商自启动页返回后状态即更新 | 从系统页返回，待设置数立即变化，无需手动点刷新 |

补充说明（需在实现时先核实）：
- 现有 `NewTodoDialog` 使用的是系统 `TimePickerDialog`（理论上到分钟），G1 的真实缺陷更可能是入口不可发现 / 回显不明确；实现前先用 Compose UI 测试复现，再按上表改造。
- `ImportScreen` 当前没有「搜索框」，G3 先定位用户所指控件（可能是粘贴原文输入框），再按 `imePadding` 方案处理。

### V1.2 收尾

- 版本 1.2 / versionCode 3；README + 本文件更新；全量测试 + signed release APK；tag `v1.2.0` + GitHub Release（资产 `TodoForce-v1.2-release.apk`）。

### 修复执行记录（分支 `release/v1.2`）

| ID | 状态 | 提交 | 测试 |
| --- | --- | --- | --- |
| G1 | ✅ | `a90cb15` + `e7ade34` | TimeInputModelTest 10 项（含 18:30 闹钟时刻）+ TimeInputContentTest 3 项 |
| G2 | ✅ | `6222b24` | LooseTextCleanerTest 11 项 + TodoImportParserTest 回归 |
| G3 | ✅ | `e68d2de` | 编译 + 导入页/弹窗滚动与 imePadding（真机复核） |
| G4 | ✅ | `9d11a98` | SettingsViewModelTest 跳转 Intent 回归 + 真机跳转 |
| G5 | ✅ | `9d11a98` | SettingsViewModelTest 自启动状态流转/持久化 + ON_RESUME 刷新 |

实现备注：
- G1 时间输入改成显式「时 : 分」+ ±5 分钟步进 + 常用时刻（含 18:30），并新增「将在 明天 18:30 提醒」预览；
  原系统 `TimePickerDialog` 虽到分钟，但在 vivo 上入口是钟面且无回显，用户无法确认是否精确到分钟。
- G3 的「草稿区搜索框」实为草稿核对表内的行内输入框；根因是 `enableEdgeToEdge` 下没有 `imePadding`，
  键盘直接盖住 1/3 屏。导入页与新建事件弹窗均已补键盘避让。
- G5 厂商自启动没有系统 API，返回后按「用户已按引导开启」记入 DataStore，待设置数立即变化。



## 0. V1.1 修复清单（真机测试反馈，2026-12-27）

来源：元宝录音/总结（`yuanbao.tencent.com/e/rm/67ba0e55...`）。按"现象 → 修复 → 验收"执行，每项单独 commit。

### A. 日历

| ID | 现象 | 修复方案 | 验收标准 |
| --- | --- | --- | --- |
| F1 | 月历农历小字（初三/初四/十八/圣诞）被裁掉一半 | 重做 `DayCell` 尺寸：固定格高、字号行高对齐、去掉 `aspectRatio` 挤压、密度点绝对定位，允许 2 行小字 | 任意月份每格农历/节日文字完整可见，不截断；Pad 与手机均验证 |
| F2 | 只能上月/下月，缺上周/下周与快速跳年/月 | 月/周模式分离导航：月模式「‹ 年月选择器 › + 今天」；周模式「上周/下周」；点标题弹出年月快速选择面板 | 可一次跳到任意年月；周模式可上周/下周；均能一键回今天 |

### B. 新建待办 & 完成记录

| ID | 现象 | 修复方案 | 验收标准 |
| --- | --- | --- | --- |
| F3 | 提醒时间无法精确到某小时某分钟（只能选 5/15/30/60） | 新增「自定义提前」：分钟输入（1–1440）；时间选择保持 HH:mm 精度并回显 | 可选"提前 7 分钟"等任意值，保存后闹钟按该偏移注册 |
| F4 | 完成"今日待办"后没有完成记录 | `TodoItem` 增加 `completedAt`（Room v2 + Migration）；今日页新增"已完成"分组与"今日完成 N 项"统计 | 勾选后进入已完成分组并显示完成时间；可取消勾选还原 |
| F5 | 优先级含义不清（"优先级是什么意思"） | 新建模态与卡片补说明：高=最优先、中=默认、低=有空再做；卡片标签加 tooltip 文案 | 新建页有明确说明文字；列表标签可辨识 |

### C. 沉浸倒计时

| ID | 现象 | 修复方案 | 验收标准 |
| --- | --- | --- | --- |
| F6 | 自定义时长最小单位是分钟，无秒 | 支持 `mm:ss` 输入与 30 秒/1 分钟预设；`FocusTimer` 以秒为最小单位 | 可设 0:30、1:30 等；归零准确触发 |
| F7 | 1 分钟倒计时显示错位 | 大数字改为等宽数字 + 单行居中，容器 `fillMaxWidth` + `textAlign.Center`；计时改为"截止时间戳"驱动，消除 `delay(1000)` 漂移 | 数字始终水平/垂直居中；60s 计时误差 ≤1s |
| F8 | 戴耳机时铃声不走耳机 | 检测输出设备（有线/USB/蓝牙），有耳机时使用 `USAGE_MEDIA`+`STREAM_MUSIC` 路由，否则 `USAGE_ALARM`；ToneGenerator 兜底同样分流 | 连耳机时铃声从耳机出；拔耳机恢复外放 |
| F9 | 稍后只有 5 分钟/1 小时 | 扩为 5 / 10 / 30 / 60 分钟四档，全屏页与通知按钮同步 | 四档均可点击并按时再次响铃 |

### D. 设置 / 保活

| ID | 现象 | 修复方案 | 验收标准 |
| --- | --- | --- | --- |
| F10 | 白名单不能一键跳转，跳到权限页却没有操作说明 | 每项先弹"操作说明"对话框（分步图文文案），确认后直达对应系统页；vivo 自启动尝试厂商 Intent 并回退应用详情 | 每项都能一键跳转；跳转前看到明确步骤 |

### E. 导入

| ID | 现象 | 修复方案 | 验收标准 |
| --- | --- | --- | --- |
| F11 | 选择图片导入卡死、黑屏 | 只接受文本类 MIME；限制 2MB；二进制/乱码检测给出提示；IO 线程读取 + 加载态，主线程不做解析 | 选图片不崩溃，明确提示"请选择文本文件"；大文件被拒绝 |
| F12 | 粘贴文本后预览未按固定格式排列 | 预览改为"标准化 6 列"只读表格（任务名/日期/时间/优先级/重复/备注），原始文本折叠可查 | 解析后预览即为规范列，和草稿表一致 |
| F13 | 无时间/无日期的待办"入库成功"但日历看不到 | 今日页新增"待安排（无日期）"分组；日历密度统计含全天项；入库结果提示"其中 M 项无日期" | 无日期任务在今日页可见可编辑；有日期全天任务在日历密度点可见 |

### F. 收尾

| ID | 内容 | 验收 |
| --- | --- | --- |
| F14 | 版本号 1.1 / versionCode 2、README/V1.1 说明、Release 资产、回归全量测试 | `./gradlew testDebugUnitTest assembleRelease` 通过；GitHub Release `v1.1.0` 含 APK |

### 修复执行记录（分支 `release/v1.1`）

| ID | 状态 | 提交 | 测试 |
| --- | --- | --- | --- |
| F1 | ✅ | `ee1eda4` | TodayScreenTest 回归 |
| F2 | ✅ | `ee1eda4` | CalendarViewModelTest 5 项 |
| F3 | ✅ | `90d0a98` | 编译 + 模态交互 |
| F4 | ✅ | `90d0a98` | TodoRepositoryTest / TodayViewModelTest |
| F5 | ✅ | `90d0a98` | TodayScreenTest |
| F6 | ✅ | `8da86a4` | FocusTimerTest 11 项 |
| F7 | ✅ | `8da86a4` | FocusTimerTest syncRemaining 用例 |
| F8 | ✅ | `7cce10c` | RingRouteTest 3 项 |
| F9 | ✅ | `7cce10c` | ReminderScreenTest 2 项 |
| F10 | ✅ | `d29028a` | SettingsScreenTest / SettingsViewModelTest |
| F11 | ✅ | `abb4e46` | ImportFileGuardTest 7 项 |
| F12 | ✅ | `abb4e46` | ImportViewModelTest 9 项 |
| F13 | ✅ | `44d2075` | TodayScreenTest 3 项 |
| F14 | ✅ | 见 Release `v1.1.0` | 全量 89 项通过 + signed release APK |

> 版本隔离：`main` 与 tag `v1.0.0` 保持 V1.0 原样；以上改动仅在 `release/v1.1`。V1.2 的反馈不在此分支处理。

---

## 1. 任务队列状态总览

| 任务 | 内容 | 状态 | 主要验证 |
| --- | --- | --- | --- |
| T1 | 工程骨架（Gradle / Compose / Room / DataStore / WindowSizeClass） | ✅ 完成 | `assembleDebug` 通过，产出 APK |
| T2 | 数据层（TodoItem / ReminderAlarm / FocusSession / RepeatRule + DAO + Repository + SyncAdapter 占位） | ✅ 完成 | `TodoRepositoryTest` 14 项通过 |
| T3 | 强提醒核心（提前N分+到点双闹钟 / 全屏 / 循环渐强 / 持续震动 / 显式停止 / FGS） | ✅ 完成 | `ReminderPlannerTest` 14 + `ReminderScreenTest` 2 + 状态流转单测 |
| T4 | 重启/杀进程补响（BOOT_COMPLETED 重排 + 过期 PENDING 补弹并标记“错过补响”） | ✅ 完成 | `rescheduleAll` / `scanMissed` 单测 + 真机 adb 步骤 |
| T5 | 导入（SAF / 粘贴 / 规范 v1 / 宽松模式 / 草稿核对 / 批量入库注册提醒） | ✅ 完成 | `TodoImportParserTest` 13 + `ImportViewModelTest` 5 |
| T6 | 沉浸倒计时（纯黑全屏 / 控制条 / 归零复用强提醒） | ✅ 完成 | `FocusTimerTest` 8 |
| T7 | UI 方案B（今日两态 / 日历 / 导入 / 新建模态 / 强提醒全屏 / 设置可靠性页） | ✅ 完成 | `TodayScreenTest` 2 + 手工核对清单 |
| T8 | 权限与保活配置（Manifest 全量权限 + vivo 白名单引导） | ✅ 完成 | `AndroidManifest.xml` + 设置页引导 |
| T9 | 回归与验收（全量测试 + 本文档 + 手工清单 + 运行说明） | ✅ 完成 | 58/58 单测通过 |

最终结果：**58 个单元/UI 测试全部通过，`assembleDebug` 产出可安装 APK**。

---

## 2. 环境与限制

- 构建环境：JDK 17、Gradle 8.14.9（wrapper）、Android SDK 34 / build-tools 34.0.0、AGP 8.7.3、KSP 2.0.21-1.0.28
- 本机**无 Android 设备/模拟器**，`connectedDebugAndroidTest` 无法执行；因此：
  - 逻辑（解析器、调度计算、状态机、倒计时、数据层）用 JVM 单测覆盖；
  - 页面渲染与交互用 **Robolectric + Compose UI Test** 覆盖（今日页两态、强提醒页按钮）；
  - 锁屏亮屏、循环铃声、震动、重启补响、厂商白名单等**硬件行为写入第 6 节手工验收清单**。
- 沙箱内 Robolectric 无法直连 Maven 下载 `android-all`，构建脚本支持离线模式：
  ```bash
  export ROBOLECTRIC_DEPS_DIR=/path/to/robolectric-deps   # 内含 android-all-instrumented-14-robolectric-10818077-i6.jar
  ```
  未设置该环境变量时行为与常规工程一致（自动下载）。

---

## 3. 测试与构建命令

```bash
# 全量单元测试（含 Robolectric Compose UI 测试）
./gradlew testDebugUnitTest

# 编译并打包 Debug APK
./gradlew assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk

# 安装到设备
adb install -r app/build/outputs/apk/debug/app-debug.apk

# 若环境有模拟器/真机，可跑仪器测试（本项目未强制依赖）
./gradlew connectedDebugAndroidTest
```

测试文件与用例数：

| 测试类 | 用例数 | 覆盖点 |
| --- | --- | --- |
| `domain/alarm/ReminderPlannerTest` | 14 | 日期/时间解析、提前 0/5/15/30/60 分钟、全天不排闹钟、过期不注册、稍后时间、每日/每周/每月下次实例、月末夹取、结束日期、倒数天数、重复规则编解码 |
| `data/TodoRepositoryTest` | 14 | Room CRUD、CRUD 联动闹钟、勾选完成取消闹钟、完成/稍后5分/稍后1小时/紧急退出状态流转、错过扫描、重启重排、删除清理、重复任务生成下周期、倒数日排序、专注会话落库 |
| `domain/importfile/TodoImportParserTest` | 13 | 规范 v1 正常文件、空字段默认、非法值回退+行内报错、缺任务名标红、超 6 列并入备注、列不足补空、无表头宽松解析、宽松模式整行任务名、关键词识别、注释/空行/分隔行跳过、CRLF+BOM+全角竖线、单数字小时、空输入 |
| `domain/focus/FocusTimerTest` | 8 | 初始态、运行才递减、归零只触发一次、重置预设、中止、开始/暂停切换、进度、预设列表 |
| `ui/importscreen/ImportViewModelTest` | 5 | 加载文件生成草稿、非法行标记、勾选/取消、行内编辑转合法、宽松模式重解析、批量入库仅合法勾选项且注册闹钟 |
| `ui/ReminderScreenTest` | 2 | 强提醒页渲染、三个显式按钮触发对应动作（无关闭 X） |
| `ui/TodayScreenTest` | 2 | Pad 展开（月历+双列）与手机折叠（周条+卡片流）渲染 |
| **合计** | **58** | 全部通过（0 skipped / 0 failed） |

---

## 4. 各任务实现记录

### T1 工程骨架

- 改动文件：`settings.gradle.kts`、`build.gradle.kts`、`gradle/libs.versions.toml`、`gradle.properties`、`app/build.gradle.kts`、`app/src/main/AndroidManifest.xml`、`res/values/*`、`MainActivity.kt`、`TodoForceApp.kt`、`ui/theme/*`
- 关键点：Version Catalog 统一版本；Compose BOM；Room + KSP；DataStore；`material3-window-size-class`
- 测试：`./gradlew assembleDebug` → BUILD SUCCESSFUL（`app-debug.apk`）
- 遗留手工项：无

### T2 数据层

- 改动文件：`data/model/Models.kt`、`data/local/Daos.kt`、`data/local/AppDatabase.kt`、`data/repository/TodoRepository.kt`、`data/repository/ReminderCoordinator.kt`、`data/repository/FocusRepository.kt`、`data/prefs/SettingsRepository.kt`、`data/remote/SyncAdapter.kt`、`di/AppContainer.kt`、`domain/time/AppClock.kt`
- 模型：`TodoItem`（UUID/分类/日期/时间/优先级/重复/提前分钟/备注/状态/来源/时间戳/稍后时间/错过标记）、`ReminderAlarm`（LEAD|EXACT、SCHEDULED|FIRED|ACKNOWLEDGED|SNOOZED|MISSED、ackAction）、`FocusSession`、`RepeatRule`（编码为 `interval/days/dayOfMonth/endDate` 字符串）
- 架构：MVVM + Repository，`ReminderCoordinator` 统一"待办 → 闹钟记录 → 系统闹钟"与响铃后状态流转；`AlarmGateway`、`AppClock` 可注入，便于单测
- SyncAdapter 空实现：`NoopSyncAdapter`（预留 pull/push）
- 测试：`TodoRepositoryTest` 14 项通过

### T3 强提醒核心

- 改动文件：`alarm/AndroidAlarmGateway.kt`、`alarm/ReminderService.kt`、`alarm/ReminderNotifier.kt`、`alarm/AlarmReceiver.kt`、`alarm/ReminderActivity.kt`、`ui/reminder/ReminderScreen.kt`、`domain/alarm/ReminderPlanner.kt`、`domain/alarm/AlarmGateway.kt`、`res/values/themes.xml`（Reminder 纯黑主题）
- 实现：
  - `AlarmManager.setAlarmClock()` 注册提前 N 分钟（默认 0，可选 5/15/30/60）与到点双闹钟；精确闹钟权限被收回时退化为 `setAndAllowWhileIdle`
  - 到点：`AlarmReceiver` → 记录 FIRED → 启动 `ReminderService` 前台服务（`mediaPlayback`）+ 常驻高优通知（`CATEGORY_ALARM` + `fullScreenIntent`）+ 直接拉起 `ReminderActivity`
  - 全屏页：`setShowWhenLocked` / `setTurnScreenOn`（API 27+），Android 10 走 `FLAG_SHOW_WHEN_LOCKED|FLAG_TURN_SCREEN_ON|FLAG_DISMISS_KEYGUARD` 兼容分支；`FULL_WAKE_LOCK(ACQUIRE_CAUSES_WAKEUP)`；隐藏系统栏；`FLAG_KEEP_SCREEN_ON`；`BackHandler` 消费返回键
  - 声音：`MediaPlayer` + `USAGE_ALARM` 循环播放系统闹铃，音量每 1.2s 递增（0.25→1.0）渐强；无闹铃资源时回退 `ToneGenerator`；`AudioManager` 申请 `USAGE_ALARM` 焦点
  - 震动：`VibrationEffect.createWaveform([0,700,300], 0)` 循环
  - 无自动关闭：服务/通知/Activity 均无超时与 X 按钮；只有"完成 / 稍后5分钟 / 稍后1小时 / 紧急退出（长按3秒或双指下滑）"才停止
  - 紧急退出：长按 3 秒（带进度条）或双指下滑 220dp，触发后停止响铃并记录（状态 MISSED、非补响标记）
- 测试：`ReminderPlannerTest`（14）+ `ReminderScreenTest`（2）+ 状态流转单测
- 遗留手工项：见第 6 节 T3 清单（真机铃声/震动/亮屏）

### T4 重启 / 杀进程补响

- 改动文件：`alarm/BootReceiver.kt`、`alarm/MissedRecallGate.kt`、`TodoForceApp.kt`、`ReminderCoordinator`（`rescheduleAll` / `scanMissed`）
- 实现：
  - `BootReceiver` 监听 `BOOT_COMPLETED` / `QUICKBOOT_POWERON` / `TIME_SET` / `TIMEZONE_CHANGED` / `MY_PACKAGE_REPLACED`：`rescheduleAll()` 重排未来闹钟 + `scanMissed()` 扫描过期 PENDING
  - 过期项 → 状态 `MISSED`、`missedRecall=true`，并立刻补弹全屏循环响铃（界面显示"错过补响"徽标）
  - 冷启动：`TodoForceApp.onCreate` → `MissedRecallGate.scanOnAppStart`
  - 稍后提醒（SNOOZED + `snoozeUntil`）在重排时恢复
- adb 模拟与验收：

```bash
# 1) 模拟开机：应重排未来闹钟，并对过期项补响
adb shell am broadcast -a android.intent.action.BOOT_COMPLETED -n com.todoforce.app/.alarm.BootReceiver

# 2) 模拟时间变更
adb shell am broadcast -a android.intent.action.TIME_SET -n com.todoforce.app/.alarm.BootReceiver

# 3) 强杀进程后冷启动补响
adb shell am force-stop com.todoforce.app
adb shell monkey -p com.todoforce.app -c android.intent.category.LAUNCHER 1

# 4) 查看系统闹钟是否登记（应出现 setAlarmClock 记录）
adb shell dumpsys alarm | grep -i -A3 todoforce
```
- 判定：锁屏状态下 ≤5s 亮屏全屏并响铃；界面含"错过补响"；点击"完成/稍后"后不再补响
- 测试：`rescheduleAll` / `scanMissed` / 状态流转单测通过

### T5 导入模块

- 改动文件：`domain/importfile/TodoImportParser.kt`、`ui/importscreen/ImportScreen.kt`、`ui/importscreen/ImportViewModel.kt`
- 实现：
  - SAF `ActivityResultContracts.OpenDocument()` 读取 `.todo/.txt/.md`，UTF-8，免存储权限；粘贴文本对话框
  - 严格规范 v1：跳过 `#` 注释 / 表头 / 分隔行；`|` 分列，不足补空，超 6 列并入备注；非法日期/时间/优先级/重复回退默认并在行内提示；任务名必填，为空行标红且 `selected=false` 不阻塞其它行
  - 宽松模式：整行作任务名，正则提取 `YYYY-MM-DD` / `HH:MM`，失败置全天；无表头时自动切换宽松模式并给出提示
  - 草稿核对表：勾选 / 任务 / 日期 / 时间 / 优先级 / 重复 / 备注，支持行内编辑（文本列直接改、优先级与重复点击循环切换）、非法行标红
  - 批量入库：仅勾选且合法的行入库，逐条注册提醒
- Pad 双栏 / 手机上下堆叠
- 测试：`TodoImportParserTest`（13）+ `ImportViewModelTest`（5）

### T6 沉浸倒计时

- 改动文件：`domain/focus/FocusTimer.kt`、`ui/focus/FocusViewModel.kt`、`ui/focus/FocusScreen.kt`
- 实现：
  - 纯黑全屏、超大等宽数字 + 任务名 + "轻触屏幕呼出控制" + 右上"常亮"
  - 隐藏系统栏（`WindowInsetsControllerCompat`）、`FLAG_KEEP_SCREEN_ON`，退出页面自动恢复
  - 半透明底部控制条：5/10/15/25/30/60（默认 25 高亮）+ 自定义 + 开始/暂停 + 退出（二次确认）；轻触空白隐藏
  - 归零 → `FocusViewModel.finishedEvent` → `ReminderService.start`，完全复用 T3 强提醒链路
  - 状态机：RUNNING/PAUSED/FINISHED/ABORTED，仅在 RUNNING 递减，归零只触发一次
- 测试：`FocusTimerTest`（8）
- 遗留手工项：真机常亮与系统栏隐藏效果

### T7 UI 方案B

- 改动文件：`ui/AppRoot.kt`、`ui/theme/Color.kt`、`ui/theme/Theme.kt`、`ui/components/Calendar.kt`、`ui/today/TodayScreen.kt`、`ui/today/TodayViewModel.kt`、`ui/calendar/CalendarScreen.kt`、`ui/calendar/CalendarViewModel.kt`、`ui/importscreen/*`、`ui/focus/*`、`ui/settings/*`、`ui/newtodo/NewTodoDialog.kt`、`ui/reminder/ReminderScreen.kt`、`util/DateFormats.kt`、`util/LunarCalendar.kt`
- 视觉：米白 `#F7F5F1`、卡片 `#FFFFFF`、主字 `#2B2B2B`、次字 `#8A8A8A`、强调 `#6E8B8C`、高优/今天 `#D98C7A`、周末 `#C96B6B`、圆角 16dp、深色主题适配
- 响应式：`WindowSizeClass`（Expanded ≥840dp）→ 左侧窄导航（今日/日历/倒计时/设置）+ 分栏；手机 → 底部 4 Tab
- 今日页：
  - Pad 展开：顶栏"今天 12月12日 周六 | 收起日历 | +新建 | +导入" + 左月历（农历小字/节日/周末红/今天圆形高亮/密度点）+ 右上今日待办 + 右下倒数日（升序）
  - Pad 折叠：展开日历按钮 + 周条胶囊高亮 + 满宽双列
  - 手机：默认折叠 = 日期大标题 + 周条 + 待办卡片流 + 倒数日；展开 = 月历面板 + 当日待办 + 倒数日
- 日历 Tab：月历密度点、当日待办、本周 7 列密度条、月/周切换（周模式显示周条）
- 导入页：Pad 双栏 / 手机上下；入口卡 + 预览框 + 草稿表 + 批量入库
- 新建事件模态：取消 / 新建事件 / 完成；分类胶囊（提醒/日程/课程/倒数日/生日/纪念日）；内容、日期、时间、提醒方式（默认"任务发生时"）、重复（默认不重复）、优先级、备注
- 强提醒全屏：左上当前时间 + 星期；中间任务名 + 超大时间 + "响铃中"（呼吸点）；底部 完成/稍后5分钟/稍后1小时；右下"长按3秒或双指下滑紧急退出"
- 设置/可靠性页：7 项状态（通知/精确闹钟/全屏通知/悬浮窗/电池白名单/自启动/前台服务）+ 顶级"可用 x/7"+ 逐项跳转 + vivo 白名单引导 + "5 分钟后测试提醒"
- 说明：农历使用系统 ICU `ChineseCalendar`（无外部数据表）；二十四节气未实现，列入后续迭代
- 测试：`TodayScreenTest`（2）

### T8 权限与保活配置

- 改动文件：`app/src/main/AndroidManifest.xml`、`res/values/themes.xml`、`ui/settings/*`
- Manifest 权限：`POST_NOTIFICATIONS`、`SCHEDULE_EXACT_ALARM`、`USE_EXACT_ALARM`、`USE_FULL_SCREEN_INTENT`、`SYSTEM_ALERT_WINDOW`、`FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_MEDIA_PLAYBACK`、`WAKE_LOCK`、`VIBRATE`、`RECEIVE_BOOT_COMPLETED`、`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`、`DISABLE_KEYGUARD`、`READ_EXTERNAL_STORAGE(maxSdk=32 兼容)`
- 组件：`ReminderActivity`（`excludeFromRecents`、`showWhenLocked`、`turnScreenOn`、独立 taskAffinity、纯黑主题）、`ReminderService`（`foregroundServiceType=mediaPlayback`）、`AlarmReceiver`、`ReminderActionReceiver`、`BootReceiver`
- 保活链路：setAlarmClock 精确闹钟 → 前台服务常驻通知 → FULL_WAKE_LOCK 亮屏 → fullScreenIntent + 直接 startActivity 兜底 → BOOT_COMPLETED 重排补响 → 引导白名单
- **vivo S7 白名单设置步骤**：
  1. 设置 → 电池 → 后台耗电管理 → 允许 TodoForce「高耗电后台运行」
  2. 设置 → 应用管理 → TodoForce → 自启动 开启、关联启动 允许
  3. 最近任务卡片下拉锁定后台（避免一键清理）
  4. 设置 → 电池 → 关闭睡眠模式 / 省电限制
  5. 设置 → 应用管理 → TodoForce → 权限：通知、精确闹钟、悬浮窗（后台弹出界面）
  6. 设置 → 电池 → 电池优化 → TodoForce 选择「不优化」
  7. 完成设置后在 App 设置页点击「5 分钟后测试提醒」，锁屏等待验证 ≤5s 亮屏响铃

### T9 回归与验收

- 全量命令：`./gradlew testDebugUnitTest assembleDebug`
- 结果：58/58 测试通过；APK 构建成功
- 交付物：本文件、可运行工程、第 6 节真机手工验收清单、第 3 节命令汇总

---

## 5. 关键设计说明

- **响铃不可自动消失**：`ReminderService` 仅在收到 `ReminderActionReceiver` 的 ACK 广播时停止；通知为 `ongoing`，无删除按钮；全屏页无 X、无返回。
- **状态机**：`PENDING → (响铃) FIRED → COMPLETED / SNOOZED(→ 新闹钟) / MISSED(紧急退出或过期)`；`AlarmState` 同步记录 `ACKNOWLEDGED/SNOOZED/MISSED`，便于回溯。
- **补响幂等**：`scanMissed` 只处理 `status=PENDING` 且已过期项，处理后置 `MISSED`，避免重复补响。
- **重复任务**：完成时按 `RepeatRule`（每天/每周/每月，支持结束日期）生成下一实例并注册提醒。
- **可测性**：所有时间计算走 `AppClock` + 纯函数 `ReminderPlanner`；闹钟通过 `AlarmGateway` 抽象，单测使用 `FakeAlarmGateway`。

---

## 6. 真机手工验收清单（vivo S7 / Android 10 重点）

### T3 强提醒

- [ ] 新建 3 分钟后、提前提醒 0 分钟的任务，**锁屏**放置：到点 ≤5s 自动亮屏并全屏弹出，任务名与超大时间正确，显示"响铃中"
- [ ] 铃声通过 `USAGE_ALARM` 播放且音量渐强（静音/振动模式下仍应响铃，视系统设置而定）
- [ ] 震动持续不停，与铃声同步
- [ ] 放置 10 分钟不做任何操作：不自动关闭、通知不消失、铃声不中断（重点：无自动超时）
- [ ] 点击"完成"：铃声/震动/通知立即停止，系统闹钟已取消（`dumpsys alarm` 无残留）
- [ ] 点击"稍后5分钟"：5 分钟后再次全屏响铃；"稍后1小时"同理
- [ ] 长按右下提示 3 秒：进度条走满后停止响铃；双指下滑同样可停止
- [ ] 通知栏三个按钮（完成/稍后5分钟/稍后1小时）均生效
- [ ] 响铃期间通知栏存在常驻"TodoForce 提醒服务运行中"前台服务通知
- [ ] 提前提醒：提前 5 分钟任务在到点前 5 分钟出现一次提醒，到点再次提醒
- [ ] 返回键无法关闭全屏页

### T4 重启 / 杀进程补响

- [ ] 建一条"1 分钟后"的任务 → 立刻重启手机 → 开机后闹钟仍在（`adb shell dumpsys alarm | grep -i todoforce` 有记录），到点正常响铃
- [ ] 建一条已过期（改系统时间或等待）的 PENDING 任务 → `adb shell am force-stop com.todoforce.app` → 重新打开 App → 自动全屏补响并显示"错过补响"
- [ ] 执行第 3 节 BOOT_COMPLETED 广播 → 过期项立即补响，未过期项重排成功
- [ ] 稍后提醒中的任务在重启后仍会在原定时间再次响铃

### T6 倒计时

- [ ] 进入倒计时页：纯黑全屏、系统栏隐藏、屏幕常亮不熄灭
- [ ] 轻触屏幕呼出底部控制条，25 分钟胶囊高亮；轻触空白处隐藏
- [ ] 自定义分钟数生效；开始/暂停按钮状态正确
- [ ] 设 1 分钟（自定义）→ 归零瞬间进入强提醒全屏并循环响铃
- [ ] 退出需二次确认；确认后回到今日页

### T7/T8 界面与可靠性

- [ ] Pad（Y900 4K）：左窄导航 + 左右分栏，今日页展开/收起日历两态正常，文字清晰不模糊
- [ ] 手机：底部 4 Tab；今日默认折叠；展开月历正常；导入页上下堆叠、草稿表可横向滚动编辑
- [ ] 新建事件模态：分类胶囊、日期/时间选择、提醒方式与重复默认值正确
- [ ] 设置页 7 项状态与实际系统开关一致，点击可跳转对应系统页面
- [ ] vivo 白名单 7 步全部完成后，"5 分钟后测试提醒"锁屏可正常亮屏响铃
- [ ] 深色模式下界面配色可读、不发灰

---

## 7. Demo 运行说明

1. 安装：`adb install -r app/build/outputs/apk/debug/app-debug.apk`（或 Android Studio 直接 Run）
2. 首次启动：允许通知权限；进入「设置」页逐项开启精确闹钟 / 全屏通知 / 悬浮窗 / 电池白名单
3. 体验路径：
   - 「+新建」创建 2 分钟后的提醒 → 锁屏等待 → 验证强提醒
   - 「+导入」→ 选择 `.todo/.txt/.md` 或粘贴规范文本 → 勾选草稿 → 批量入库
   - 「倒计时」Tab → 选 1 分钟自定义 → 开始 → 归零复用强提醒
   - 「设置」→「5 分钟后测试提醒」验证完整链路
4. 示例导入文本（可直接保存为 `plan.todo`）：

```text
# TodoForce 导入文件 v1
# 生成日期: 2026-12-26
任务名 | 日期 | 时间 | 优先级 | 重复 | 备注
-----|------|------|--------|------|------
背单词 | 2026-12-27 | 07:00 | 高 | 每天 | Unit5
交物理作业 | 2026-12-27 | 23:59 | 高 | 不重复 |
买文具 | 2026-12-28 |  | 低 | 不重复 | 笔+本
```

---

## 8. 已知边界（MVP 明确不做 / 后续迭代）

- 不做桌面小组件、广告、社交、强制登录、云同步（`SyncAdapter` 仅接口占位）
- 不做拍照 OCR（P2）与自然语言添加（P3）
- 农历纪念日已支持，二十四节气未实现（V1.1）
- 全屏拉起在部分厂商（vivo/OPPO/小米）需白名单配合，无白名单时依赖通知全屏 Intent
- 电磁/静音策略：遵循系统闹钟音量与勿扰设置，不强制突破
