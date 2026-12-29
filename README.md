# TodoForce

待办 + 强提醒 Android 应用（方案B UI）。Kotlin 2.0.21 · Jetpack Compose(Material3) · MVVM + Repository · Room · DataStore。

- minSdk 29（Android 10，覆盖 vivo S7）· targetSdk 34 · 包名 `com.todoforce.app`
- 适配：Lenovo Y900 13 平板（≥840dp 左窄导航 + 左右分栏）/ vivo S7（强提醒端）
- 版本：**v2.1**（versionName `2.1` / versionCode `4`）

## 版本隔离

| 分支 / 标签 | 说明 |
| --- | --- |
| `main` + tag `v1.0.0` | V1.0 基线，冻结不再改动 |
| `release/v1.1` + tag `v1.1.0` | V1.1 真机反馈修复（F1–F14），冻结 |
| `release/v1.2` + tag `v1.2.0` | V1.1 二次真机反馈修复（G1–G5），冻结 |
| `release/v2.1` + tag `v2.1.0` | V2.1：V1 遗留修复（H1–H3）+ OCR / 互传 / MCP / 小组件 / 自然语言 |

## V2.1 内容

### V1 遗留修复
- **H1** 到点自动弹出关铃界面：闹钟广播里直接拉起全屏页，服务按 0/1/5/15 秒重试；4 次仍不可见时用悬浮窗兜底（完成 / 稍后 10 分钟 / 打开应用）。设置页把「后台弹出界面 / 悬浮窗」标为必开，并新增「立即测试全屏提醒（3 秒后）」走真实闹钟链路。
- **H2** 返回二次确认：任意页面侧滑/返回一次只提示「再按一次才会退出」，在提示上再返回或点「退出」才真正结束；非今日 Tab 先回今日，导入页先退出导入。
- **H3** 新建事件精简：提醒方式只保留「任务发生时」+ 用户自己维护的常用提前量（首次为空，可增删）；重复新增「自定义」——每隔 N 天/周/月 + 星期多选 + 结束日期。

### V2.1 新功能
- **N1 图片转待办**：拍照/相册 → 本地 ML Kit 中文 OCR（离线，飞行模式可用）→ 自动断句清洗 → 草稿核对入库；可选填 OpenAI 兼容接口做更强的结构化整理（密钥仅存本机）。
- **N2 局域网互传**：前台服务内嵌 HTTP（8765），手机开热点后平板/电脑浏览器打开地址即可查看并新增待办。
- **N3 桌面小组件**：今日待办最多 5 条 + 今日完成数 + 最近倒数日，点勾选框直接完成。
- **N4 自然语言添加**：今日页「一句话添加」，支持「明天下午3点 交材料 提前10分钟」「每周一三五 晨跑」「3天后 交房租 重要」等句式，实时预览解析结果。
- **N5 MCP 服务**：`POST /mcp` 提供 `initialize` / `tools/list` / `tools/call`，暴露 `list_todos`、`create_todo` 两个工具，供 DeepSeek、Harness、WorkBuddy 等外部 AI 读取与创建待办。

## V1.2 修复内容（来自 V1.1 真机测试反馈）

- **G1** 时间精确到分钟：新建事件改为显式「时 : 分」输入（可直接输入 18:30）+ ±5 分钟步进 + 常用时刻快捷项；弹窗内与主弹窗都显示「将在 明天 18:30 提醒」预览，保存值与预览一致。
- **G2** 导入更简洁：宽松模式新增文本清洗——合并 OCR 软换行、去页眉页脚/页码、去项目符号与序号、去纯符号乱码行、压缩全角空格与零宽字符；任务名只保留可读文字。
- **G3** 键盘不再遮挡：导入页加 `imePadding` + `imeNestedScroll`，新建事件弹窗内容可滚动并避让键盘，草稿表可滚动查看。
- **G4** 真正跳转系统页：去掉 `resolveActivity` 预检（Android 11+ 包可见性会误判），改为直接 `startActivity` 并捕获异常逐个回退；说明弹窗按钮统一为「去系统设置」。
- **G5** 状态实时更新：设置页注册 `ON_RESUME` 观察者，从系统页返回自动刷新；厂商自启动返回后标记为已确认并持久化，待设置数立即变化。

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

./gradlew testDebugUnitTest      # 115 项单测 / Compose UI 测试
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease        # 未签名 release APK（用 apksigner 签）
```

签名产物命名：`TodoForce-v1.2-release.apk`。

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
