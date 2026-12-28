package com.todoforce.app.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

/** 待办分类（PRD 新建事件分类胶囊）。 */
enum class TodoCategory { REMINDER, SCHEDULE, COURSE, COUNTDOWN, BIRTHDAY, ANNIVERSARY }

/** 优先级：高/中/低，默认中。 */
enum class Priority { HIGH, MEDIUM, LOW }

/** 重复规则类型。 */
enum class RepeatType { NONE, DAILY, WEEKLY, MONTHLY, CUSTOM }

/** 待办状态。MISSED 用于“错过补响”标记。 */
enum class TodoStatus { PENDING, COMPLETED, SNOOZED, MISSED }

/** 数据来源。MVP 只用 MANUAL / IMPORT。 */
enum class TodoSource { MANUAL, IMPORT, OCR }

/** 闹钟类型：提前提醒 / 到点提醒。 */
enum class AlarmKind { LEAD, EXACT }

/** 闹钟状态。 */
enum class AlarmState { SCHEDULED, FIRED, ACKNOWLEDGED, SNOOZED, MISSED }

/** 提醒被处理的方式。稍后档位：5 / 10 / 30 / 60 分钟（F9）。 */
enum class AckAction { COMPLETE, SNOOZE_5M, SNOOZE_10M, SNOOZE_30M, SNOOZE_1H, EMERGENCY_EXIT }

/** 倒计时状态。 */
enum class FocusState { RUNNING, PAUSED, FINISHED, ABORTED }

/**
 * 重复规则详情（PRD 6 中的数据模型）。
 * 以字符串形式落在 TodoItem.repeatDetail，格式由 [RepeatRuleCodec] 负责编解码。
 * [unit] 仅 [RepeatType.CUSTOM] 使用：day / week / month，表示「每隔 N 天/周/月」。
 */
data class RepeatRule(
    val type: RepeatType = RepeatType.NONE,
    val interval: Int = 1,
    val daysOfWeek: List<Int>? = null,
    val dayOfMonth: Int? = null,
    val endDate: String? = null,
    val unit: String? = null,
) {
    companion object {
        val NONE = RepeatRule(RepeatType.NONE)
    }
}

/** 重复规则编解码：`interval=1;days=1,3;dayOfMonth=15;endDate=2026-12-31`（全部可省略）。 */
object RepeatRuleCodec {
    fun encode(rule: RepeatRule): String? {
        if (rule == RepeatRule.NONE && rule.type == RepeatType.NONE) return null
        val parts = mutableListOf<String>()
        if (rule.interval != 1) parts += "interval=${rule.interval}"
        rule.unit?.let { parts += "unit=$it" }
        rule.daysOfWeek?.let { parts += "days=" + it.joinToString(",") }
        rule.dayOfMonth?.let { parts += "dayOfMonth=$it" }
        rule.endDate?.let { parts += "endDate=$it" }
        return parts.joinToString(";")
    }

    fun decode(type: RepeatType, detail: String?): RepeatRule {
        if (detail.isNullOrBlank()) return RepeatRule(type)
        var interval = 1
        var days: List<Int>? = null
        var dayOfMonth: Int? = null
        var endDate: String? = null
        var unit: String? = null
        detail.split(";").forEach { token ->
            val idx = token.indexOf('=')
            if (idx <= 0) return@forEach
            val key = token.substring(0, idx).trim()
            val value = token.substring(idx + 1).trim()
            when (key) {
                "interval" -> interval = value.toIntOrNull()?.coerceAtLeast(1) ?: 1
                "unit" -> unit = value.takeIf { it in setOf("day", "week", "month") }
                "days" -> days = value.split(",").mapNotNull { it.trim().toIntOrNull() }
                    .filter { it in 1..7 }.ifEmpty { null }
                "dayOfMonth" -> dayOfMonth = value.toIntOrNull()?.coerceIn(1, 31)
                "endDate" -> endDate = value.ifBlank { null }
            }
        }
        return RepeatRule(type, interval, days, dayOfMonth, endDate, unit)
    }
}

/** 待办实体。date 形如 2026-12-27，time 形如 07:00（空 = 全天 / 无具体时刻）。 */
@Entity(tableName = "todo_items")
data class TodoItem(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val title: String,
    val category: TodoCategory = TodoCategory.REMINDER,
    val date: String? = null,
    val time: String? = null,
    val priority: Priority = Priority.MEDIUM,
    val repeatType: RepeatType = RepeatType.NONE,
    val repeatDetail: String? = null,
    val reminderOffsetMinutes: Int = 0,
    val note: String? = null,
    val status: TodoStatus = TodoStatus.PENDING,
    val source: TodoSource = TodoSource.MANUAL,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    /** 完成时间戳（毫秒）；取消勾选时清空。用于“今日完成”记录与统计。 */
    val completedAt: Long? = null,
    val snoozeUntil: Long? = null,
    /** 是否因重启/杀进程而“错过补响”。 */
    val missedRecall: Boolean = false,
) {
    val repeatRule: RepeatRule get() = RepeatRuleCodec.decode(repeatType, repeatDetail)
    val isAllDay: Boolean get() = time.isNullOrBlank()
}

/** 提醒闹钟实体：每次调度落一条，用于追踪状态与补响。 */
@Entity(tableName = "reminder_alarms")
data class ReminderAlarm(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val todoId: String,
    val triggerAt: Long,
    val kind: AlarmKind,
    val state: AlarmState = AlarmState.SCHEDULED,
    val firedAt: Long? = null,
    val ackAction: AckAction? = null,
)

/** 专注倒计时会话。 */
@Entity(tableName = "focus_sessions")
data class FocusSession(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val taskName: String,
    val durationSec: Int,
    val presetMinutes: Int? = null,
    val startedAt: Long = 0L,
    val state: FocusState = FocusState.RUNNING,
)
