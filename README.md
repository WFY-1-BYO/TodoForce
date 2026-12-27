# TodoForce

待办 + 强提醒 Android 应用（方案B UI）。Kotlin 2.0.21 · Jetpack Compose(Material3) · MVVM + Repository · Room · DataStore。

- minSdk 29（Android 10，覆盖 vivo S7）· targetSdk 34 · 包名 `com.todoforce.app`
- 适配：Lenovo Y900 13 平板（≥840dp 左窄导航 + 左右分栏）/ vivo S7（强提醒端）
- 版本：**v1.1**（versionName `1.1` / versionCode `2`）

## 版本隔离

| 分支 / 标签 | 说明 |
| --- | --- |
| `main` + tag `v1.0.0` | V1.0 基线，冻结不再改动 |
| `release/v1.1` + tag `v1.1.0` | 本次真机反馈修复版本（F1–F14） |

V1.2 的待办项不进入 `release/v1.1`，避免两个版本互相污染。

## V1.1 修复内容（来自真机测试反馈）

### 日历
- **F1** 农历/节日小字不再被裁切：月历单元格固定格高，小字最多两行，密度点绝对定位。
- **F2** 导航升级：标题两侧 `‹ ›` 按月（周模式则按周）翻页；点标题弹「年 / 月」快速选择面板；新增「今天」一键回到当前日期。

### 新建与完成
- **F3** 提醒时间支持任意提前量：预设 0/5/15/30/60 分钟，另有「自定义」可输入 1–1440 分钟。
- **F4** 完成记录：`completedAt` 落库（Room v1→v2 迁移），今日页拆出「已完成」分组，显示「今日完成 N 项」与「完成于 HH:mm」，取消勾选可还原。
- **F5** 优先级说明：新建模态与今日列表统一显示「高 = 最优先 · 中 = 默认 · 低 = 有空再做」。

### 沉浸倒计时
- **F6** 秒级时长：新增 0:30 / 1:00 预设，自定义支持 `mm:ss`（如 1:30）与纯分钟。
- **F7** 显示与精度：大数字等宽居中单行；计时改为「截止时间戳」驱动（250ms 轮询），60 秒误差 ≤1 秒。
- **F8** 耳机路由：检测有线/USB/蓝牙耳机，有耳机走 `USAGE_MEDIA` + `STREAM_MUSIC`，外放保持 `USAGE_ALARM` + `STREAM_ALARM`，插拔实时切换。
- **F9** 稍后提醒扩展为 5 / 10 / 30 / 60 分钟四档，全屏页与通知栏同步。

### 设置与导入
- **F10** 白名单引导：每项先弹分步操作说明，确认后直达系统页；vivo/iQOO 自启动优先厂商页面，失败回退应用详情。
- **F11** 导入不再卡死：选择器只接受 `text/*`，读取与校验在 IO 线程；2MB 上限、二进制/非 UTF-8 检测并给出明确提示。
- **F12** 预览标准化：解析后即为 6 列只读表格（任务/日期/时间/优先级/重复/备注），原始文本折叠可查可改。
- **F13** 无日期任务可见可编辑：今日页新增「待安排（无日期）」分组，点卡片可补日期；入库结果提示「其中 M 项无日期」。

## 构建与测试

```bash
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk
export ROBOLECTRIC_DEPS_DIR=/path/to/robolectric-deps   # 离线环境可省略

./gradlew testDebugUnitTest      # 89 项单测 / Compose UI 测试
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease        # 未签名 release APK（用 apksigner 签）
```

签名产物命名：`TodoForce-v1.1-release.apk`。

## 目录速览

```
app/src/main/java/com/todoforce/app/
├── alarm/        强提醒（AlarmManager、前台服务、全屏 Activity、通知）
├── data/         Room 实体与 DAO、Repository、DataStore 设置
├── domain/       纯逻辑：ReminderPlanner / FocusTimer / TodoImportParser / ImportFileGuard / RingRoute
├── ui/           Compose 页面：今日、日历、倒计时、导入、新建模态、设置
└── util/         日期与农历工具
```

更细的验收标准与手工测试清单见 [DEV_PROGRESS.md](DEV_PROGRESS.md)。
