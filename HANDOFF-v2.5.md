# TodoForce v2.5 交接文档：提醒准时性 + 动效降级修复方案

> 读者：在 WorkBuddy 接手的下一位开发者 / AI Agent。
> 基线：`release/v2.4` @ `acd038c`。先读根目录 `HANDOFF.md`（构建命令、4GB 内存坑、Robolectric 离线依赖、签名发布、已踩过的坑都在那里）。
> 来源：用户 2026-12-31 的两条真机反馈 + 两次真机录屏的逐帧复核（均为 vivo S7，Android 10）。
> 硬规则：**先可靠性、后视觉**；只增不删单测（现有 173 项必须全绿）；不改现有 UI 布局与配色；不扩大范围。
> **进度（2026-12-31）**：可观测性、F1–F5、B1–B7 已完成并提交；全量单测 223 项全绿；真机验收项仍需用户在 vivo S7 录屏确认。

---

## 0. TL;DR

两个问题，按顺序做：

| # | 问题 | 目标 | 主要落点 |
|---|---|---|---|
| A | 设 44 分的提醒 45 分才响 | 到点 ±2s 内响铃；只有"系统闹钟真丢了"才允许补发，且要能说清是哪一段慢 | `alarm/`、`ReminderCoordinator`、`BootReceiver`、设置页「提醒诊断」卡 |
| B | 动效真机 6 个缺陷：降级叠影 / 黑帧 / 顶部圆角残留 / 提交后可拖 / 删除 96px / 降级原因不可见 | 降级路径干净、标准路径无黑帧、能解释为什么降级 | `AppRoot.kt`、`MotionSpec.kt`、`TodayScreen.kt` |

**第一步永远是先加可观测性**（诊断卡 + 日志）。现在整条提醒链路上没有任何"计划时间 vs 实际到达时间"的记录，`ReminderAlarm.firedAt` 写进库后没人读——不先补这个，只能靠猜。

不许做的事：

- 不改现有 UI 布局 / 配色 / 卡片（平板工作台改版另议，不在 v2.5）。
- 不改 Room schema（除非写 Migration 且有测试）；诊断数据放 DataStore / 内存即可。
- 不删现有断言，173 项全绿；新增单测只加不减。
- 不把"打开 App 才补响"算作"准时通过"。

---

## 1. 现状基线（已在 `acd038c` 核对，不是推测）

### 1.1 提醒链路

```
保存待办
  TodoRepository.save (PENDING) → ReminderCoordinator.scheduleFor
    ├─ ReminderPlanner.triggersFor(item, now)   // 只返回"未来"的：提前 LEAD + 到点 EXACT
    └─ AndroidAlarmGateway.set → AlarmManager.setAlarmClock(AlarmClockInfo(triggerAt), firePendingIntent)
         （Android 12+ 无精确权限时 → setExactAndAllowWhileIdle → 再退 setAndAllowWhileIdle）
到点
  AlarmReceiver.onReceive (goAsync)
    → coordinator.onFired(alarmId)       // 先写库：FIRED + firedAt，并 cancel 掉该 PendingIntent
    → todoRepository.getById(todoId)      // 再读库
    → ReminderLauncher.launch(...)        // 拉全屏关铃页
    → ReminderService.start(...)          // 前台服务响铃；0/1/3/8s 重试拉全屏，1.5s 后悬浮窗兜底
App 任意启动
  TodoForceApp.onCreate → MissedRecallGate.scanOnAppStart
    → scanMissed()（overdue PENDING → MISSED）
    → rescheduleAll()（每条 pending：cancelScheduled + scheduleFor）
    → 有 missed → ReminderService.start(missed = true)
开机 / 改时间 / 改时区 / 覆盖安装
  BootReceiver → rescheduleAll + scanMissed
```

关键事实（行号对 `acd038c`）：

| 事实 | 位置 |
|---|---|
| 闹钟主 API 是 `setAlarmClock`，并非不精确的 `setAndAllowWhileIdle` | `AndroidAlarmGateway.kt:33-50` |
| 触发时**先做 2 次 DB 读写**，再拉起响铃 | `AlarmReceiver.kt:26-40` |
| 只有 App 启动（`Application.onCreate`）才重排未来闹钟 | `TodoForceApp.kt:17`、`MissedRecallGate.kt:19-50` |
| `rescheduleAll()` 会先 cancel 每条 SCHEDULED 的闹钟再重建（无差量） | `ReminderCoordinator.kt:55-62`、`179-201` |
| `scanMissed()` 的过期边界是 `exact <= now`（等号也算过期） | `ReminderPlanner.kt:77-80` |
| `BootReceiver` 只认 BOOT / TIME_CHANGED / TIMEZONE_CHANGED / MY_PACKAGE_REPLACED / QUICKBOOT | `BootReceiver.kt:47-53` |
| **没有**监听省电模式退出，**没有**监听解锁（USER_PRESENT） | `AndroidManifest.xml` receiver 段 |
| `ReminderService` 本身节奏合理：FGS + 渐强 800ms + 重试 0/1/3/8s + 1.5s 悬浮窗兜底 | `ReminderService.kt:265-311`、`379-382` |

**核心盲区**：从"闹钟该响"到"铃声响起来"的每一段都没有时间记录。`ReminderAlarm.firedAt` 只有"到达后"一个点，且写库后从未被读取；也没有"实际 `set` 时刻 / 用的哪个 API / 是否走了补发"的记录。所以现在无法判断 44→45 的 60 秒丢在哪一段。

### 1.2 已排除的事实

- 用户确认当时**不处于超级省电模式**。63 秒录屏 28.3s 的设置页原文是「省电 / 超级省电模式：**未处于省电模式**」，右侧灰底「已开启」是可靠性检查通过的标记（`granted = !powerSave || battery`），不是省电状态——上一轮把它误读成省电，已纠正。
- 同一帧可见：通知 / 精确闹钟 / 全屏通知 / 悬浮窗 / 电池优化白名单 / 自启动 等 **8/8 就绪**。
- 时间输入无取整：`TimeInputModel.normalize`（`TimeInputModel.kt:29-34`）只校验范围，不做 5 分钟对齐；"5 分钟后测试提醒"精确到秒（`SettingsViewModel.kt:252-266`）。

---

## 2. 问题 A：提醒"设 44 分、45 分才响"

用户原话：「现在可以在没有 app 后台时提醒了，但是不及时，我设的 44 分 但是 45 分他才提醒」。

### 2.1 四个候选原因与判别特征

| 代号 | 假设 | 判别特征（用 2.2 的诊断卡直接看） |
|---|---|---|
| **R1** | 闹钟被 ROM 清掉 → 44 分没到达 → 45 分用户打开 App，`MissedRecallGate` 补响 | 诊断卡**没有** `到达 13:44` 的记录；45:xx 出现 `APP_START 补发`；"已注册闹钟：0 条"出现在 44 分之前 |
| **R2** | 闹钟到了，但被 ROM 延迟（vivo 后台冻结 / 未允许「后台高耗电」） | 有 `到达` 记录，但 `到达 - 计划 ≈ 60s` |
| **R3** | 到点到了，响铃链路慢（DB 写在最前面 / 后台起服务被拦） | `到达 ≈ 13:44:00`，`响铃` 晚 60s |
| **R4** | 时间就没存成 44（保存/编辑/时区；或对提前量理解有误） | `triggerAt` 换算出来本身就是 45:00 |

> 提醒：`reminderOffsetMinutes > 0` 时会在**提前** N 分钟先响一个 LEAD，不会造成"晚"；故不列候选。

### 2.2 P0-第一步：可观测性（预计 0.5 天）

#### (1) 诊断记录 `AlarmTrace`

新建 `alarm/AlarmTrace.kt`：`AlarmTraceStore` 用 DataStore 存 JSON 环形数组（最多 50 条），数据结构：

```kotlin
data class AlarmTrace(
    val todoId: String,
    val title: String,
    val triggerAt: Long,          // 计划时间
    val scheduledAt: Long,        // 实际 set 的时刻
    val api: String,              // ALARM_CLOCK / EXACT_ALLOW_WHILE_IDLE / ALLOW_WHILE_IDLE
    val arrivedAt: Long? = null,  // AlarmReceiver.onReceive 收到
    val ringStartedAt: Long? = null, // ReminderService.onStartCommand
    val source: String,           // SCHEDULE / RESCHEDULE / BOOT / APP_START / MISSED_FALLBACK
)
```

埋点位置（写入一律 `CoroutineScope(IO)` 异步，**不得阻塞响铃**）：

| 埋点 | 位置 | 记录 |
|---|---|---|
| 调度 | `AndroidAlarmGateway.set` | `scheduledAt`、`api`、`triggerAt` |
| 到达 | `AlarmReceiver.onReceive` 第一行 | `arrivedAt`（需在 intent 里新增 `EXTRA_TRIGGER_AT`，由 `firePendingIntent` 传入） |
| 响铃 | `ReminderService.onStartCommand`（`startForegroundInternal` 之前） | `ringStartedAt` |
| 补发 | `MissedRecallGate`、`BootReceiver` | `source` |

#### (2) 设置页「提醒诊断」卡

放在"全部就绪"卡片下方，沿用现有 `SoftCard` 样式，不新增设计元素：

```
最近一次提醒
  计划 13:44:00 · 到达 13:45:07（+67s）· 响铃 13:45:07
  路径：APP_START 补发（冷启动）
已注册闹钟：1 条（最近 13:44）
```

- 显示最近 3 条 + `已注册闹钟：N 条`（`alarmDao.allScheduled().size`）。
- 如果"还有 pending 待办"但"已注册闹钟 0 条"→ 就是 R1。
- **这张卡同时是给用户的验收工具**：再出现"慢"时，先看是哪一行，不再靠猜。

#### (3) logcat（统一 TAG `TodoForceAlarm`）

```
D TodoForceAlarm: set    id=.. triggerAt=13:44:00 api=ALARM_CLOCK
D TodoForceAlarm: arrive id=.. triggerAt=13:44:00 at=13:45:07 deltaMs=67000
D TodoForceAlarm: ringStarted id=.. at=13:45:07
D TodoForceAlarm: fallback source=APP_START todoId=.. at=13:45:06
```

#### (4) 判定树

```
诊断卡里有「到达」记录吗？
├─ 没有 → R1（闹钟被清）→ 走 F4 自愈 + F5 引导
└─ 有 → 「到达 - 计划」> 3s 吗？
    ├─ 是 → R2（系统延迟）→ 走 F5（vivo 后台高耗电）+ 复核 F4
    └─ 否 → 「响铃 - 到达」> 500ms 吗？
        ├─ 是 → R3 → 走 F1
        └─ 否 → R4（时间本身是 45:00）→ 查创建/保存链路
```

### 2.3 修复项（F1–F5，无条件做）

#### F1 · 先响铃后落库（R3）

现状 `AlarmReceiver.kt:26-40`：`onFired`（DB get + upsert + cancel）→ `getById` → `launch` → `ReminderService.start`。
改成：

```kotlin
// 1) 先让铃响：intent 里已带 title，不需要先读库
ReminderService.start(context.applicationContext, todoId, title, timeText)
ReminderLauncher.launch(context.applicationContext, todoId, title, timeText.ifBlank { "现在" })
// 2) 再异步写库（失败只记日志，不影响响铃）
scope.launch {
    runCatching { app.container.coordinator.onFired(alarmId) }
    ...
}
```

验收：诊断卡 `响铃 - 到达 ≤ 200ms`。

#### F2 · `rescheduleAll` 改差量 + 全链路互斥（R1 的近亲）

现状 `ReminderCoordinator.kt:179-201` 每次 `rescheduleAll()` 都对每条 pending `scheduleFor()` → 先 `cancelScheduled()`（`55-62`）把 SCHEDULED 的 alarm 取消，再重新 `set`。
风险：若触发瞬间正好发生 App 启动（`MissedRecallGate` 会跑 `rescheduleAll`），可能取消掉"正在触发或即将触发"的那个；`triggersFor` 只给未来（`ReminderPlanner.kt:57-67`），取消后就不会再设，直接变成 MISSED。

改法：

- 给 `ReminderCoordinator` 加一个 `Mutex`，`scheduleFor / cancelScheduled / rescheduleAll / onFired / acknowledge / snooze` 全部串行。
- `rescheduleAll` 做**差量**：同 `(todoId, triggerAt, kind)` 且 `state == SCHEDULED` 的记录不 cancel、不重设；只补齐缺失的；`triggerAt <= now + 2000ms` 的跳过（交给 AlarmReceiver 或 scanMissed）。

#### F3 · `scanMissed` 的边界与"真丢失"判定

- `ReminderPlanner.isOverdue`（`77-80`）是 `!exact.isAfter(now)`，`now == exact` 也算过期。改为严格 `exact.isBefore(now)`（去掉等号）。
- `ReminderCoordinator.scanMissed`（`207-227`）：只把**系统里已经没有 SCHEDULED 闹钟**的 overdue 待办判为 missed。若 `alarmDao.getByTodo(item.id)` 还有 `state == SCHEDULED`，说明系统闹钟还在（马上会响/正在响），不要重复补。避免"App 一启动就补响又把正在触发的当 missed 又响一次"。
- 补发时 `ReminderService.start(missed = true)` 的文案保留（"错过的提醒"），用户能一眼分辨是补发。

#### F4 · 自愈事件补齐（v3 方案的 P0 第一条）—— 注意 Android 8+ 广播限制

**先纠正一个坑**：`PowerManager.ACTION_POWER_SAVE_MODE_CHANGED` 与 `Intent.ACTION_USER_PRESENT` **不在** Android 8+ 的隐式广播豁免清单里（已核对官方 Implicit broadcast exceptions 文档），`targetSdk 34` 下 **manifest 静态注册收不到**。只能在进程存活时用 `registerReceiver` 动态注册。所以"退出省电后秒级自愈"只对进程还活着的情况成立，进程被杀时只能靠兜底。

两层设计：

- **F4a 动态监听（进程存活时）**：`TodoForceApp.onCreate` 里 `ContextCompat.registerReceiver(..., RECEIVER_NOT_EXPORTED)` 监听 `PowerManager.ACTION_POWER_SAVE_MODE_CHANGED`（仅当 `!isPowerSaveMode` 时 `rescheduleAll() + scanMissed()`，节流同一分钟一次）；`ACTION_USER_PRESENT` 可选（解锁时补一次对账）。
- **F4b 周期对账（进程被杀后的唯一自愈）**：`WorkManager` `PeriodicWorkRequest`（15 分钟最短周期）→ `ReconcileWorker`：**只在"还有 PENDING 待办、但 `alarmDao.allScheduled()` 里找不到对应 SCHEDULED"时**才 `rescheduleAll() + scanMissed()`。
  - 需新增依赖 `androidx.work:work-runtime-ktx`（首次引入依赖不要 `--offline`，见 `HANDOFF.md` 第 4 节）；不想加依赖可用 `JobScheduler.setPeriodic(15min)` 达到同样效果。
  - 它同样受 ROM 限制（可能被延迟），只是兜底，**不算"准时"**。

验收（真机）：

- 进程存活：开/关系统省电 → 诊断卡出现一条 `RESCHEDULE` 记录。
- 进程被杀 + 闹钟被清（R1）：设 20 分钟后的待办 → 划掉 App → 等周期任务 → 诊断卡"已注册闹钟"从 0 回到 1（可能 15–30 分钟，属兜底精度）。
- 省电退出后的"下一条准时响"：进程存活时成立；进程已死未到周期对账时不成立 —— 这点要在文档/给用户的回复里写明，是系统限制，不是 bug。

#### F5 · vivo「后台高耗电」引导（R2）

- 这是 vivo 独立于「电池优化白名单」的另一套开关（i管家 → 应用管理 → TodoForce → 电池 / 后台高耗电 → 允许），系统无 API 可查。
- `SettingsScreen` 可靠性列表加一行「后台高耗电（vivo）」，沿用 `autostartConfirmed` 的手动确认模式（`SettingsRepository` 已有同类字段可参考，不加 Room 迁移）。
- 注意现有测试里若有"8/8 全部就绪"的硬编码断言，按实际改成 9/9，**保留断言本身**。

#### 说明：不做 / 不推荐

- 常驻前台服务：耗电 + 常驻通知，用户未同意，不做。
- 继续加"权限引导"页：权限已 8/8 全开，不是权限问题（v3 方案已确认）。
- 依赖 manifest 静态广播的"省电退出秒级自愈"：Android 8+ 收不到，见 F4。

### 2.4 验收标准（真机 vivo S7，逐条录屏）

| # | 场景 | 操作 | 期望 |
|---|---|---|---|
| A-1 | 前台 | 设 now+2min，停留在 App | 误差 ≤1s 响 |
| A-2 | 后台 | Home 键后等待 | 误差 ≤1s 响 |
| A-3 | 划掉 | 最近任务划掉后等待 | 误差 ≤2s 响（否则记 R1/R2，回到诊断卡） |
| A-4 | 锁屏息屏 | 锁屏等 1 分钟 | 误差 ≤2s，亮屏出全屏关铃页 |
| A-5 | 省电模式 | 打开系统省电（非超级省电） | 误差 ≤2s |
| A-6 | 超级省电 | 开超级省电 → 越过待办（允许不响）→ 退出省电 | 进程存活：退出后诊断卡立即出现重排、下一条准时；进程被杀：15 分钟内周期对账兜底（不算准时） |
| A-7 | 重启 | 重启手机 | 开机 10s 内诊断卡"已注册闹钟"恢复 |
| A-8 | 复现原场景 | 44 分设，45 分打开 App | 诊断卡能明确显示是"到达 45:07"还是"APP_START 补发" |
| A-9 | 到点前 1s 编辑保存 | 43:59 保存同一待办 | 不丢、不晚 |

### 2.5 新增单测（只增不删）

- `ReminderCoordinatorRescheduleTest`：差量重排不取消已存在闹钟；`now` 贴近触发点时跳过重设；互斥下无并发覆盖。
- `ScanMissedTest`：`now == exact` 不算 overdue；系统仍有 SCHEDULED 时不补；真丢失时补且返回 item。
- `AlarmTraceTest`：环形 50 条上限、JSON 序列化往返。
- `ReconcileDecisionTest`：纯函数"是否该重排"（有 PENDING 且无 SCHEDULED → 重排；有 SCHEDULED → 不动）；`AlarmTrace` / `MotionDecision` 相关测试见第 3 节 B7。

---

## 3. 问题 B：动效层真机问题

### 3.0 复检证据（两次录屏逐帧）

**录屏 1（63 秒，13:56–13:57）**

- 设置页 28.3s：**"未处于省电模式"**，8/8 就绪。
- Tab 切换给的是"整页叠化 + 黑帧"：18.0–18.5s 逐帧 = 今日 6 帧 → 黑 1 帧 → 日历 4 帧 → 黑 3 帧 → 日历；23.5s 一帧里今日页与设置页文字**重叠在同一位置**。
- 31.2s 倒计时 25:00 页：顶部左右两角有浅色缺口（被裁掉的 22dp 圆角露出底色）。

**录屏 2（5.45 秒，15:11，倒数日详情）**

| 时间 | 画面 |
|---|---|
| 1.370–1.388s | **全黑 2 帧** |
| 1.407s | 详情页**半透明叠在今日页上**，底部还露着今日页的「倒」徽章，两页文字重叠 |
| 1.445s 起 | 详情页不透明，顶部**直接出现 96dp 大圆**，没有 34→96 的中间尺寸、没有飞行圆 |
| 3.820–3.886s | 关闭后**全黑 4 帧** |
| 3.903s | 今日页 |

→ 翻转动效整段没有播放，走的是降级（reduced）路径：`alpha = m` 整页淡入、`bigCircleAlpha` 恒 1、飞行层不渲染（`AppRoot.kt:804` 的 `if (!motion.reduced && ...)`）。
→ 用户确认没开省电；那 `MotionPolicy.systemReduce()`（`MotionSpec.kt:80-95`）剩下三个可能：应用内「减少动效」开关、`ActivityManager.isLowRamDevice`、`Settings.Global.ANIMATOR_DURATION_SCALE == 0`。**由 B6 的诊断显示来确认。**

### B1 · 降级叠影（P0）

- 现象：`reduced` 时新页 `alpha = 1 - p` 叠在旧页上（`AppRoot.kt:626`），而 base（`showBasePage`，`591-605`）仍在渲染；`Crossfade(tween(110))`（`654-660`）再叠一层。两页文字同位置压住，不可读（录屏 1 的 23.5s、录屏 2 的 1.407s）。
- 改法：降级时**不叠页**——新页用不透明背景自己淡入（或直接瞬时替换），base 在降级路径下不再同时可见；`reduced` 时 `Crossfade` 用 `tween(0)` 或直接不包 `Crossfade`。降级的目标是"干净地 150ms 淡入"，不是"两页交叉"。
- 验收：开任意降级条件切 Tab / 开详情，抓帧无任何一帧两页文字重叠。

### B2 · 黑帧（P0）

- 现象：转场瞬间 1–4 帧全黑（录屏 2 打开 2 帧、关闭 4 帧；录屏 1 的 18.0–18.5s 也有）。
- 可疑点（按优先级）：
  1. `showBasePage`（`384-388`）在 `sheetCommitted` 后立即卸载 base；`Crossfade` 内容还没画好时底层为空。
  2. sheet 容器 `graphicsLayer` 每帧同时改 `translationY + shape + clip + shadowElevation`，且 `p <= 0.001` 时 `shadowElevation` 从 14dp 突变 0（`628-631`）→ RenderNode 重建。
  3. flip 打开首帧：`flipProgress = 0` → 详情页 `alpha = 0`（`795-799`）、`bigCircleAlpha = 0`（`389-393`）、飞行层要等 `flipTarget` 量到才挂（`804`）→ 第一帧 flip 区域什么都不可见。
  4. 已确认主主题 `windowBackground = #F7F5F1`（`themes.xml:4`），所以黑帧**不是**露窗口底色；更像 Compose 层在这一刻真的没画东西或 RenderNode 重建失败（iPhone 端无此问题，属真机渲染层）。先按 ①②③ 修，若仍复现，再查 `reminder` 主题 / 录屏硬件合成。
- 改法：① sheet / import / flip 容器加不透明背景 `background(colorScheme.background)`（`AppRoot.kt:608`、`665`、`775` 的容器）；② `p == 0` 时不做 `shape/clip/shadowElevation`；③ base 延后到新页首帧后再卸载（或用 `derivedStateOf` + 一帧延迟）；④ flip 打开时先算出 `a1` 再让 detail 参与首帧，或首帧直接把 `bigCircleAlpha = 1` 且 `alpha = 1`。
- 验收：录屏 60fps 逐帧无纯黑帧（允许 1 帧背景色）。

### B3 · `p = 0` 顶部圆角/裁切残留（P1）

- 证据：录屏 1 的 31.2s（倒计时 25:00 页顶部左右两角浅色缺口）。
- 根因：`AppRoot.kt:629-631` 的 `shape/clip/shadowElevation` 无条件生效，`p = 0`（已铺满）时仍裁掉顶部 22dp 圆角。
- 改法：`if (p > 0.001f) { shape = ...; clip = true; shadowElevation = ... } else { clip = false; shadowElevation = 0 }`（或提交后不再走这层 `graphicsLayer`）。
- 验收：四个 Tab 页铺满后四角为直角、无缺口。

### B4 · 已提交后仍可拖动（P1）

- 现象：`verticalDragProgress(enabled = !motion.reduced)`（`AppRoot.kt:634`）缺 `!sheetCommitted`，铺满后上下滑会把整页拖下来。
- 改法：`enabled = !motion.reduced && !sheetCommitted`。
- 验收：已铺满时任意位置上下滑，页面不动。

### B5 · 删除位移写死 `96f`（px）（P1）

- `TodayScreen.kt:595`：`deleteOffset.animateTo(96f, spec)`，96px 在 vivo S7 上约 35dp，几乎看不到右滑；高密度平板更小。
- 改法：`with(LocalDensity.current) { 96.dp.toPx() }` 或屏宽 25%。
- 验收：删除时右滑距离在手机/平板上视觉一致。

### B6 · 降级原因不可见（P1，同时解决 B 的启动前确认）

- `MotionPolicy.systemReduce` 只返回 Boolean，设置页只有「减少动效」开关，看不出为什么降级。
- 改法：`data class MotionDecision(val reduced: Boolean, val reasons: Set<MotionReason>)`，枚举 `APP_TOGGLE / POWER_SAVE / LOW_RAM / ANIMATOR_SCALE_ZERO`；设置页「减少动效」下方显示一行"当前：标准 / 降级（原因：系统动画缩放为 0）"。
- 验收：真机上一眼确认录屏 2 的 reduced 来源；以后也能自查。

### B7 · 测试只验常量，拦不住上面这些（P1）

- 现状 `MotionSpecTest` / `AppRootMotionTest` 是常量断言与初始渲染冒烟。
- 至少补：`MotionPolicy.shouldReduce` 四条件组合与 `MotionDecision` 原因集合；`MotionThresholds` 边界（正好 0.26 / 0.35）；`SpringProgressState` 中途改目标保留 velocity（用假时钟/手写 State 验证）。
- 布局/裁切类问题 Robolectric 测不了，留给真机录屏验收（5.2）。

---

## 4. 建议顺序与工作量

| 顺序 | 任务 | 估时 | 依赖 |
|---|---|---|---|
| 1 | 开 `release/v2.5` 分支，同步 `versionName=2.5 / versionCode=8` | 0.1d | — |
| 2 | **A-0 诊断**：AlarmTrace + 设置页「提醒诊断」卡 + logcat | 0.5d | — |
| 3 | **A-1 ~ A-5**：F1 先响后落库、F2 差量重排+互斥、F3 扫描边界、F4 自愈事件、F5 vivo 引导 | 1.0–1.5d | 2 |
| 4 | 新增单测 + 全量 173 项回归 | 0.5d | 3 |
| 5 | **B1–B6** 动效修复（改 `AppRoot.kt` / `TodayScreen.kt` / `MotionSpec.kt` / `theme`） | 1.0d | — |
| 6 | B7 行为单测 + 回归 | 0.5d | 5 |
| 7 | 打包 v2.5 APK → 用户真机验收（第 5 节清单） | 0.2d | 4,6 |

> 动效 B 与提醒 A 可并行，但**不要混在一个 commit**里（v2.4 的 `6a9cfd3` 把动效和提醒补丁混在了一起，导致无法单独回滚，本轮引以为戒）。建议按 `fix(alarm):`、`fix(motion):`、`test:`、`docs:` 拆开。

---

## 5. 交付前验收清单

### 5.1 单测与构建

- [x] 原有 173 项全绿（不删断言）
- [x] 新增 `ReminderCoordinatorRescheduleTest` / `ScanMissedTest` / `AlarmTraceTest` / `BootActionTest` / `MotionPolicyTest`（共 223 项全绿）
- [x] `assembleRelease` 成功（本轮新生成 keystore，别名 `todoforce`；与 v2.4 签名不同，需先卸载旧版再装）
- [x] 更新 `DEV_PROGRESS.md`、`README.md` 版本表、`HANDOFF.md`

### 5.2 真机验收（vivo S7，逐条录屏）

提醒（对照 2.4 的 A-1 ~ A-9）：

- [ ] 设 now+2min：前台 / 后台 / 划掉 / 锁屏息屏 四个场景误差均 ≤2s
- [ ] 44 分设、45 分打开 App：诊断卡能说清是"到达晚"还是"补发"
- [ ] 超级省电退出后：进程存活 → 立即重排；进程被杀 → ≤15 分钟周期对账恢复到"已注册闹钟 ≥1"
- [ ] 重启后 10s 内"已注册闹钟"恢复

动效：

- [ ] **先确认**：设置页「减少动效」开关关闭、系统动画缩放 = 1x、读一遍 B6 的降级原因
- [ ] 标准路径：今日↔日历↔倒计时↔设置 任意互切都是抽纸上推；逐帧无黑帧
- [ ] 降级路径（打开系统省电或应用内「减少动效」）：切 Tab 是干净的 150ms 淡入，无叠影、无黑帧
- [ ] 倒数日徽章打开/关闭详情：34→96 连续放大；全流程无黑帧
- [ ] 导入页右推 + 左缘右滑返回
- [ ] 四个 Tab 铺满后顶部无圆角缺口
- [ ] 已铺满后上下滑不能拖动整页
- [ ] 删除待办右滑距离正常

### 5.3 汇报要求

- 无法真机验证的项目（时长手感、到点响铃）明确说明，不假定通过。
- 给出可下载的签名 APK 与 Release 链接。

---

## 6. 后续 backlog（本轮不做）

1. **重复任务未处理就断链**：`createNextRepeat` 只在 `acknowledge(COMPLETE)` 里调用（`ReminderCoordinator.kt:158-176`）。若用户既不完成也不处理（直接错过），次日不会再有提醒。建议：每日/每周任务在过期时先推进到下一周期再标 MISSED。
2. **平板工作台（K9）**：`HANDOFF.md` 第 7 节有方向，但用户明确"不做平板工作台改版"，动效只落在现有 UI。
3. 常驻前台服务做"秒级对账"（用户未同意，耗电 + 常驻通知）——不做。
4. 诊断卡做成可导出文本（便于用户截图/复制发给开发者）。

---

## 7. 边界与红线（沿用并强调）

- 「不背单词」只是动效手法参考，**不复制它的界面/配色/Tab 结构**；保持 TodoForce 现有 `Color.kt`、`SoftCard`、`WeekStrip`、底部 4 Tab、导入页、深色倒计时页、倒数日圆徽章。
- 只动画 transform / opacity；禁止布局动画、blur、着色器背景、长 stagger、粒子、视差、无限呼吸。
- 动效参数不得进入 Alarm / PendingIntent / Room 写入路径；动效代码不得阻塞响铃（包括诊断写入）。
- 不改 `AlarmScheduler` 之外的调度语义？—— 本轮的 F1–F4 就是改调度语义，但必须**只增安全性、不降低可靠性**，且每条改动都要有单测。
- 每次改完：`git status` 确认没有 `.apk` / `dist/` / `.logs/` / `.uploads/` / `*.jks` / 工作区 PDF 被提交。
- 版本隔离：只动新开的 `release/v2.5`，v2.4 及更早分支/tag 一律不动。
- 回复用户用中文；代码注释用中文。

---

## 附录 A：给 WorkBuddy 的第一条指令（可直接复制）

```text
请先读仓库根目录的 HANDOFF.md 和 HANDOFF-v2.5.md（分支 release/v2.4 @ acd038c 为基线）。
本轮任务只做 HANDOFF-v2.5.md 里的「问题 A（提醒准时性）」与「问题 B（动效降级修复）」，不要做平板 UI 改版，不要改现有 UI 配色/布局。

请按以下顺序执行，每做完一步先跑全量单测再继续：
1. 开 release/v2.5 分支，同步 versionName 2.5 / versionCode 8。
2. 先做 2.2 的可观测性：AlarmTrace + 设置页「提醒诊断」卡 + logcat 埋点。
3. 再做 F1-F5（AlarmReceiver 先响后落库、rescheduleAll 差量+互斥、scanMissed 边界与真丢失判定、F4a 进程内动态监听省电广播 + F4b 周期对账兜底、vivo 后台高耗电引导）。注意 F4 不要写 manifest 静态广播——Android 8+ 收不到，细节见 HANDOFF-v2.5.md。
4. 然后做 B1-B7（降级不叠页、黑帧修复、p=0 不裁圆角、提交后禁止拖动、删除位移改成 dp、降级原因显示、补行为单测）。
5. 每个修复单独 commit（fix(alarm): / fix(motion): / test: / docs:），不要混提交。
6. 原有 173 项单测必须全绿，新增测试只加不删。
7. 完成后按 HANDOFF-v2.5.md 第 5 节验收清单逐条给出实测/未验证说明，并构建签名 APK。

注意：本环境没有 adb/模拟器，无法真机验证；时长、黑帧、到点响铃等只能由用户真机录屏确认，不要写"已验证通过"。构建命令与内存坑见 HANDOFF.md 第 4 节。
```

## 附录 B：与本仓库其它文档的关系

| 文档 | 作用 |
|---|---|
| `HANDOFF.md` | 全项目交接（构建/发布/已知坑/下一步），**先读** |
| `HANDOFF-v2.5.md`（本文件） | 本轮两个问题的诊断、修复方案与验收 |
| `DEV_PROGRESS.md` | 版本进度表，改完记得更新 |
| `PRD-v1.0.md` | 产品需求基线 |
