package com.todoforce.app.net

import com.todoforce.app.data.model.Priority
import com.todoforce.app.data.model.TodoCategory
import com.todoforce.app.data.model.TodoItem
import com.todoforce.app.data.model.TodoStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** V2.2：热点互传快照编解码。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SyncCodecTest {

    @Test
    fun `snapshot round trip keeps all fields`() {
        val item = TodoItem(
            id = "fixed-id",
            title = "交材料",
            category = TodoCategory.COURSE,
            date = "2026-12-30",
            time = "15:30",
            priority = Priority.HIGH,
            repeatType = com.todoforce.app.data.model.RepeatType.WEEKLY,
            repeatDetail = "days=1,3",
            reminderOffsetMinutes = 15,
            note = "带身份证",
            status = TodoStatus.PENDING,
            source = com.todoforce.app.data.model.TodoSource.OCR,
            createdAt = 100L,
            updatedAt = 200L,
            completedAt = null,
            snoozeUntil = null,
            missedRecall = false,
        )
        val encoded = SyncCodec.encodeSnapshot("dev-a", "手机", listOf(item))
        val snapshot = SyncCodec.decodeSnapshot(encoded)
        assertNotNull(snapshot)
        assertEquals("dev-a", snapshot!!.deviceId)
        assertEquals("手机", snapshot.deviceName)
        assertEquals(1, snapshot.todos.size)
        val restored = snapshot.todos.first()
        assertEquals(item.id, restored.id)
        assertEquals(item.title, restored.title)
        assertEquals(item.category, restored.category)
        assertEquals(item.date, restored.date)
        assertEquals(item.time, restored.time)
        assertEquals(item.priority, restored.priority)
        assertEquals(item.repeatType, restored.repeatType)
        assertEquals(item.repeatDetail, restored.repeatDetail)
        assertEquals(item.reminderOffsetMinutes, restored.reminderOffsetMinutes)
        assertEquals(item.note, restored.note)
        assertEquals(item.status, restored.status)
        assertEquals(item.source, restored.source)
        assertEquals(item.createdAt, restored.createdAt)
        assertEquals(item.updatedAt, restored.updatedAt)
    }

    @Test
    fun `device info round trip`() {
        val encoded = SyncCodec.encodeDevice("dev-b", "平板", 8765)
        val info = SyncCodec.decodeDevice(encoded)
        assertNotNull(info)
        assertEquals("dev-b", info!!.deviceId)
        assertEquals("平板", info.name)
        assertEquals(8765, info.port)
    }

    @Test
    fun `invalid snapshot returns null`() {
        assertEquals(null, SyncCodec.decodeSnapshot("not json"))
        assertTrue(SyncCodec.decodeSnapshot("""{"todos":[]}""")!!.todos.isEmpty())
    }
}
