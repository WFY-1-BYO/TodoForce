package com.todoforce.app.alarm

import android.app.Application
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** V2.5：AlarmTrace 环形上限、JSON 往返与调度→到达→响铃更新链路。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AlarmTraceTest {

    private fun trace(index: Int, arrivedAt: Long? = null, ringStartedAt: Long? = null) = AlarmTrace(
        todoId = "todo-$index",
        title = "提醒 $index",
        triggerAt = 1_000L + index,
        scheduledAt = 900L + index,
        api = AlarmTraceStore.API_ALARM_CLOCK,
        arrivedAt = arrivedAt,
        ringStartedAt = ringStartedAt,
        source = AlarmTraceStore.SOURCE_SCHEDULE,
    )

    /** 内存版 DataStore，避免真实 DataStore 在 Robolectric 跨测试留下全局状态。 */
    private class FakePreferencesDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        private val mutex = Mutex()
        override val data: Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            mutex.withLock {
                val next = transform(state.value)
                state.value = next
                next
            }
    }

    @Test
    fun `codec round trips fields including nullable timestamps`() {
        val items = listOf(
            trace(1, arrivedAt = 1_067L, ringStartedAt = 1_068L),
            trace(2),
        )
        val decoded = AlarmTraceCodec.decode(AlarmTraceCodec.encode(items))
        assertEquals(items, decoded)
        assertNull(decoded[1].arrivedAt)
        assertNull(decoded[1].ringStartedAt)
    }

    @Test
    fun `codec tolerates blank or corrupted json`() {
        assertEquals(emptyList<AlarmTrace>(), AlarmTraceCodec.decode(null))
        assertEquals(emptyList<AlarmTrace>(), AlarmTraceCodec.decode(""))
        assertEquals(emptyList<AlarmTrace>(), AlarmTraceCodec.decode("{not-json"))
    }

    @Test
    fun `ring buffer keeps at most fifty newest traces`() {
        var list = emptyList<AlarmTrace>()
        for (i in 1..60) {
            list = AlarmTraceRules.append(list, trace(i))
        }
        assertEquals(50, list.size)
        assertEquals("todo-11", list.first().todoId)
        assertEquals("todo-60", list.last().todoId)
    }

    @Test
    fun `upsert scheduled updates pending record in place and appends after arrival`() {
        var list = AlarmTraceRules.append(emptyList(), trace(1))
        val rescheduled = trace(1).copy(scheduledAt = 2_000L, source = AlarmTraceStore.SOURCE_RESCHEDULE)
        list = AlarmTraceRules.upsertScheduled(list, rescheduled)
        assertEquals(1, list.size)
        assertEquals(2_000L, list.single().scheduledAt)

        // 已到达后再次调度视为新一条记录
        list = AlarmTraceRules.markArrived(list, "todo-1", "提醒 1", 1_001L, 1_050L)
        val again = trace(1).copy(scheduledAt = 3_000L)
        list = AlarmTraceRules.upsertScheduled(list, again)
        assertEquals(2, list.size)
        assertEquals(1_050L, list.first().arrivedAt)
        assertEquals(3_000L, list.last().scheduledAt)
    }

    @Test
    fun `mark arrived matches triggerAt and keeps first arrival`() {
        var list = listOf(
            trace(1).copy(todoId = "todo-a", triggerAt = 100L),
            trace(1).copy(todoId = "todo-a", triggerAt = 200L),
        )
        list = AlarmTraceRules.markArrived(list, "todo-a", "提醒", 200L, 260L)
        assertNull(list[0].arrivedAt)
        assertEquals(260L, list[1].arrivedAt)

        list = AlarmTraceRules.markArrived(list, "todo-a", "提醒", 200L, 999L)
        assertEquals(260L, list[1].arrivedAt)
    }

    @Test
    fun `mark arrived without schedule record appends synthetic arrival`() {
        val list = AlarmTraceRules.markArrived(
            emptyList(), "todo-x", "升级前的提醒", 5_000L, 5_100L,
        )
        val only = list.single()
        assertEquals(5_100L, only.arrivedAt)
        assertEquals(5_000L, only.triggerAt)
        assertEquals(AlarmTraceStore.API_UNKNOWN, only.api)
    }

    @Test
    fun `ring started updates latest matching or fallback record`() {
        var list = listOf(
            trace(1).copy(todoId = "todo-f", triggerAt = 500L),
            AlarmTraceRules.fallbackTrace("todo-f", "错过提醒", 500L, AlarmTraceStore.SOURCE_APP_START),
        )
        list = AlarmTraceRules.markRingStarted(list, "todo-f", "错过提醒", 500L, 5_120L)
        assertEquals(2, list.size)
        // 默认匹配同一 triggerAt 的最新一条（补发记录）
        assertEquals(5_120L, list.last().ringStartedAt)
        assertNull(list.last().arrivedAt)
    }

    @Test
    fun `formatting helpers produce diagnostic strings`() {
        assertEquals("+67s", AlarmTraceStore.formatDelta(1_000L, 68_000L))
        assertEquals("-2s", AlarmTraceStore.formatDelta(10_000L, 8_000L))
        assertNull(AlarmTraceStore.formatDelta(1_000L, null))
        assertEquals("--:--:--", AlarmTraceStore.formatClock(0L))
        assertTrue(AlarmTraceStore.sourceLabel(AlarmTraceStore.SOURCE_APP_START).contains("APP_START"))
    }

    @Test
    fun `store persists scheduled arrived and ring started asynchronously`() = runBlocking {
        val dataStore = FakePreferencesDataStore()
        val store = AlarmTraceStore(dataStore, CoroutineScope(Dispatchers.Unconfined))
        val todoId = "trace-store-1"
        val triggerAt = 1_700_000_000_000L

        store.recordScheduledAsync(
            todoId = todoId,
            title = "持久化测试",
            triggerAt = triggerAt,
            scheduledAt = triggerAt - 5_000L,
            api = AlarmTraceStore.API_ALARM_CLOCK,
            source = AlarmTraceStore.SOURCE_SCHEDULE,
        )
        val scheduled = store.traces().last { it.todoId == todoId }
        assertEquals(AlarmTraceStore.SOURCE_SCHEDULE, scheduled.source)
        assertNull(scheduled.arrivedAt)

        store.recordArrivedAsync(todoId, "持久化测试", triggerAt, triggerAt + 67_000L)
        val arrived = store.traces().last { it.todoId == todoId }
        assertNotNull(arrived.arrivedAt)
        assertEquals(triggerAt + 67_000L, arrived.arrivedAt)

        store.recordRingStartedAsync(todoId, "持久化测试", triggerAt, triggerAt + 67_200L)
        val rang = store.traces().last { it.todoId == todoId }
        assertEquals(triggerAt + 67_200L, rang.ringStartedAt)

        store.clear()
        assertTrue(store.traces().isEmpty())
    }
}
