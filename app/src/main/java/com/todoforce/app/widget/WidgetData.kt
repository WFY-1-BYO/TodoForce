package com.todoforce.app.widget

import com.todoforce.app.data.model.TodoItem
import com.todoforce.app.data.model.TodoStatus
import com.todoforce.app.domain.alarm.ReminderPlanner
import java.time.LocalDate

/**
 * N3 小组件数据快照（纯函数，便于单测）：
 * 今天未完成的待办最多 [limit] 条 + 今日完成数 + 最近一个未来倒数日。
 */
object WidgetData {

    data class Snapshot(
        val pending: List<TodoItem>,
        val total: Int,
        val done: Int,
        val countdown: TodoItem? = null,
        val countdownDays: Long? = null,
    ) {
        val countText: String
            get() = if (total == 0) "今天暂无安排" else "完成 $done/$total"
    }

    fun snapshot(
        todayItems: List<TodoItem>,
        countdowns: List<TodoItem>,
        today: LocalDate,
        limit: Int = 5,
    ): Snapshot {
        val pending = todayItems
            .filter { it.status != TodoStatus.COMPLETED }
            .sortedWith(compareBy({ it.time.isNullOrBlank() }, { it.time ?: "" }))
            .take(limit)
        val done = todayItems.count { it.status == TodoStatus.COMPLETED }
        val next = countdowns
            .mapNotNull { item ->
                val days = ReminderPlanner.daysUntil(item.date, today) ?: return@mapNotNull null
                if (days < 0) null else item to days
            }
            .minByOrNull { it.second }
        return Snapshot(
            pending = pending,
            total = todayItems.size,
            done = done,
            countdown = next?.first,
            countdownDays = next?.second,
        )
    }
}
