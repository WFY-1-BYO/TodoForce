> 来源：`.uploads/TodoForce PRD v.docx`（原样转成 Markdown，未改内容）

# TodoForce PRD v1.0（定稿·可直接交 Trae）

## 1. 产品概述与目标

- 定位：待办+强提醒 Android App。解决①提醒太温和→全屏+循环铃声+震动，不显式处理绝不消失；②手写计划数字化→外部AI生成 .todo 文件导入草稿核对入库。

- 设备硬约束：规划端 Lenovo Y900 13 平板（4K大屏分栏）；提醒端 vivo S7（Android 10，后台保活重点）；纯本地优先、无广告、无强制账号；同步预留接口，MVP单机。

- MVP目标：①息屏到点≤5s亮屏响铃，循环到点“完成/稍后5分钟/稍后1小时”，重启/杀进程补响；②导入 .todo/.txt/.md+粘贴文本+宽松逐行解析+草稿核对；③折叠日历两态；④纯黑全屏沉浸倒计时，结束复用强提醒。

- 明确不做：桌面小组件、广告、社交、强制登录、MVP云同步。

## 2. 用户场景与核心流程（文字版）

- 场景：A手写计划→外部AI(DeepSeek/元宝)按规范生成.todo→App导入核对入库→到点强提醒；B专注倒计时结束触发强提醒；C平板规划+手机强提醒。

- 主流程：

[手写计划]→[外部AI生成.todo/.txt/.md]→[App选文件/粘贴/宽松解析]→[草稿核对可编辑]→[批量入库Room]→[有日期时间: AlarmManager.setAlarmClock注册提前N分+到点]→[到点:全屏Activity+USAGE_ALARM循环+震动]→[显式点完成/稍后5m/稍后1h/紧急退出，否则持续响]；无时间→全天待办/倒数日。

- 补响流程：重启(BOOT_COMPLETED)或杀进程后启动→扫描PENDING且已过期→补全屏循环响铃并标记“错过补响”。

## 3. 参考竞品（已选定基线）

- 沉浸倒计时：Minimal Clock https://github.com/moshanghua1227/minimal-clock （纯黑全屏、常亮、轻触唤控制；借交互）

- 强提醒+日历页：Ringdo https://github.com/PavanKumarKosuri/ringdo （setAlarmClock、锁屏全屏、USAGE_ALARM循环、持续震动、Nag稍后、重启重注册；借逻辑不借配色）

- 手机日历/倒数卡片流：ZZPBY/tickcount https://github.com/ZZPBY/tickcount （低饱和莫兰迪、卡片流、日历结构、倒数日；小组件不做）

## 4. 功能清单与验收（P0-P3）

P0 强提醒引擎

- 提前N分钟(默认0，可选5/15/30/60)+到点双闹钟，均setAlarmClock。

- 到点≤5s亮屏弹全屏Activity；USAGE_ALARM循环+渐强；持续震动；无关闭X。

- 仅点完成/稍后5分钟/稍后1小时/紧急退出才停，绝不自动消失。

- 锁屏FULL_WAKE_LOCK+setTurnScreenOn/fullScreenIntent；息屏≤5s亮。

- 重启/强杀后扫描过期PENDING补响并标记错过。

- 稍后落库重注册；完成取消后续提前提醒。

- 紧急退出：长按3秒或双指下滑，记录日志。

P1 沉浸倒计时

- 纯黑全屏仅超大数字+任务名，隐藏系统栏；点击呼出控制条；KEEP_SCREEN_ON常亮。

- 预设5/10/15/25/30/60分钟(25高亮)+自定义；结束复用P0强提醒；退出需长按/二次确认+紧急出口。

P1 待办导入

- SAF选.todo/.txt/.md(UTF-8)+粘贴文本+宽松模式逐行解析(每行至少任务名，正则提取日期HH:mm，失败全天)。

- 严格按导入格式v1解析6列；非法行标红说明且不阻塞合法行。

- 草稿表格展示勾选/任务/日期/时间/优先级/重复/备注，可行内编辑，批量入库并注册提醒。

P2 折叠日历+日/周总览+倒数日

- Pad默认展开左月历右列表，可折叠为周条+满宽双列；手机默认折叠当前周条+卡片流，可展开月历。

- 月/周切换，公历大字+农历小字+节气节日，周末红/今天高亮；点某天日总览；周总览横向7列密度；倒数日按剩余天数升序。

- P2增强不阻塞：拍照离线中文OCR生成草稿。

P3 手动添加

- 自然语言解析(“明天下午3点开会”)；重复每天/每周/每月+自定义间隔/星期/截止；完成自动生成下周期实例。

## 5. 界面与交互（方案B已锁定）

- 视觉：浅色米白#F7F5F1、卡片白#FFFFFF、主字#2B2B2B、次字#8A8A8A、强调灰蓝青绿#6E8B8C、高优/今天低饱和珊瑚#D98C7A、周末低饱和红#C96B6B；圆角16px轻阴影；中文无衬线；深色友好。强提醒/倒计时纯黑#000000白大字。手机端AI图乱码英文一律替换真实中文。

- 响应式：Pad(≥840dp)左侧窄导航(今日/日历/倒计时/设置)+左右分栏；手机底部4Tab+上下堆叠。

- Pad今日展开：顶栏“今天 12月12日 周六 | 收起日历 +新建 +导入”；左月历(农历/节气/周末红/今天圆形高亮)；右上今日待办(复选框+名+时间+高标签)；右下倒数日卡片(图标+名+10天/12天/13天升序)。

- Pad今日折叠：顶栏“展开日历”；当前周条一~日胶囊高亮；下方满宽双列今日待办/倒数日。

- 手机今日：折叠默认=日期大标题+周条+待办卡片流+倒数日+底Tab；展开=月历面板+当日待办+倒数日。

- 日历Tab(Pad)：左月历带密度点；右上当日待办；右下本周总览横向7列密度条；顶栏月/周切换+新建。

- 导入页(Pad双栏/手机上下)：左入口(选择文件/粘贴文字/宽松模式)+预览框；右解析草稿表格(勾选/任务/日期/时间/优先级/重复/备注)；右下“批量入库”。

- 新建事件模态：取消/新建事件/完成；分类胶囊 提醒(默认)/日程/课程/倒数日/生日/纪念日；内容、时间、提醒方式(默认任务发生时)、重复(默认不重复)、备注；底部完成。

- 强提醒全屏：左上“23:59 周六”；中任务名+超大23:59+“响铃中”；底三按钮 完成(主色)/稍后5分钟/稍后1小时；右下“长按3秒或双指下滑紧急退出”；无X无导航。

- 倒计时：隐藏态中央25:00+专注写作+“轻触屏幕呼出控制”+右上常亮；呼出态底部半透明控制条 5/10/15/25/30/60/自定义/开始暂停/退出+“轻触空白处隐藏”；归零进强提醒。

- 设置/可靠性页：顶部可用/待设置数；逐项状态+去设置：通知、精确闹钟、全屏通知/悬浮窗、后台弹出、电池白名单、自启动、前台服务；含vivo引导。

## 6. 数据模型 + 导入格式规范

- TodoItem: id(UUID), title必填, category(REMINDER/SCHEDULE/COURSE/COUNTDOWN/BIRTHDAY/ANNIVERSARY), date?(YYYY-MM-DD), time?(HH:mm), priority(HIGH/MEDIUM/LOW默认MEDIUM), repeatRule(NONE/DAILY/WEEKLY/MONTHLY/CUSTOM), repeatDetail?(JSON), reminderOffsetMinutes默认0, note?, status(PENDING/COMPLETED/SNOOZED/MISSED), source(MANUAL/IMPORT/OCR), createdAt/updatedAt, snoozeUntil?

- ReminderAlarm: id, todoId, triggerAt, kind(LEAD/EXACT), state(SCHEDULED/FIRED/ACKNOWLEDGED/SNOOZED/MISSED), firedAt?, ackAction?(COMPLETE/SNOOZE_5M/SNOOZE_1H/EMERGENCY_EXIT)

- FocusSession: id, taskName, durationSec, presetMinutes?, startedAt, state(RUNNING/PAUSED/FINISHED/ABORTED)

- RepeatRule: type, interval, daysOfWeek?, dayOfMonth?, endDate?

- SyncAdapter占位: pull():List<TodoItem>/push(items)，MVP空实现。

【TodoForce 导入格式规范 v1】

- 纯文本UTF-8，扩展名.todo（兼容.txt/.md）

- 文件头两行注释：# TodoForce 导入文件 v1 / # 生成日期: YYYY-MM-DD

- 第三行表头固定：任务名 | 日期 | 时间 | 优先级 | 重复 | 备注

- 第四行分隔：-----|------|------|--------|------|------

- 之后每行一条待办，字段用|分隔，共6列

- 字段规则：任务名必填；日期YYYY-MM-DD空=无日期；时间HH:MM(24h)空=全天；优先级高/中/低空=中；重复不重复/每天/每周/每月空=不重复；备注可空

- 示例：

背单词 | 2026-12-27 | 07:00 | 高 | 每天 | Unit5

交物理作业 | 2026-12-27 | 23:59 | 高 | 不重复 |

买文具 | 2026-12-28 |  | 低 | 不重复 | 笔+本

- 兜底：跳过前两行#、表头、分隔行；按|切分不足补空、超6列合并进备注；非法值回退默认；宽松模式整行作任务名+正则提日期时间。

## 7. 技术方案

- Kotlin+Jetpack Compose(Material3)；minSdk29(Android10覆盖vivo S7)，targetSdk34。

- 响应式：WindowSizeClass+BoxWithConstraints，≥840dp Pad左导航分栏，否则手机底Tab堆叠。

- 存储Room+DataStore；提醒AlarmManager.setAlarmClock()+ForegroundService(响铃/震动/常驻通知)+BroadcastReceiver(开机/时间变更)。

- 全屏Activity+WAKE_LOCK+setTurnScreenOn/setShowWhenLocked(兼容旧flag)；音频MediaPlayer USAGE_ALARM循环渐强；SAF读文件免存储权限；倒计时前台服务+AlarmManager双保险；OCR(P2)端侧中文后置。

- 兼容：Y900 4K用dp/sp+矢量防模糊；vivo S7 Android10走全屏兼容分支+重点白名单引导；单机优先预留SyncAdapter。

## 8. 权限与后台保活

- 权限：POST_NOTIFICATIONS、SCHEDULE_EXACT_ALARM/USE_EXACT_ALARM、USE_FULL_SCREEN_INTENT、SYSTEM_ALERT_WINDOW、FOREGROUND_SERVICE(_MEDIA_PLAYBACK)、WAKE_LOCK、VIBRATE、RECEIVE_BOOT_COMPLETED、REQUEST_IGNORE_BATTERY_OPTIMIZATIONS、READ_EXTERNAL_STORAGE(Android10兼容优先SAF)、相机/图片(P2再申请)。

- Android10保活：①setAlarmClock精确闹钟；②响铃启ForegroundService常驻通知；③FULL_WAKE_LOCK(ACQUIRE_CAUSES_WAKEUP)亮屏；④fullScreenIntent全屏Activity+SYSTEM_ALERT_WINDOW兜底；⑤BOOT_COMPLETED重排+过期补响；⑥防杀依靠闹钟拉起+白名单。

- vivo S7引导：设置→电池→后台耗电管理/高耗电允许；应用管理→TodoForce→自启动开、关联启动允许；最近任务锁定后台；关闭睡眠/省电限制；App权限页逐项跳转(通知/精确闹钟/悬浮窗/电池优化)；首次“5分钟后测试提醒”。

## 9. 风险与决策点

- 手机配色：推荐统一Pad低饱和米白+灰蓝青绿(暖色仅卡片微调)。

- 同步：推荐MVP单机+导出导入+预留接口。

- 静音/勿扰：推荐USAGE_ALARM+引导允许闹钟，不强制破静音。

- 紧急退出：推荐长按3秒/双指下滑，防无法关停。

- 倒计时结束：推荐复用强提醒全屏。

- 小组件：明确Demo不做。

- 手机端乱码：落地全部替换中文。

## 10. 分期迭代

- MVP：①Kotlin+Compose+Room+WindowSizeClass骨架；②数据层+DAO；③P0强提醒(闹钟+全屏+循环铃声震动+稍后完成+重启补响)；④P1导入(SAF+粘贴+规范/宽松解析+草稿入库)；⑤P1倒计时(纯黑全屏+常亮+控制条+复用强提醒)；⑥今日页+折叠展开日历(Pad分栏/手机周条)；⑦新建事件模态；⑧权限与vivo白名单引导。

- V1.1：日历Tab周/日总览密度点；倒数日/农历完善；JSON导出备份；渐强音量策略。

- V1.2：拍照OCR(P2)；自然语言添加(P3)；双端同步(WebDAV/CalDAV/局域网占位)。
