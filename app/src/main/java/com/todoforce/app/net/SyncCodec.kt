package com.todoforce.app.net

import com.todoforce.app.data.model.Priority
import com.todoforce.app.data.model.TodoCategory
import com.todoforce.app.data.model.TodoItem
import com.todoforce.app.data.model.TodoSource
import com.todoforce.app.data.model.TodoStatus
import org.json.JSONArray
import org.json.JSONObject

/**
 * V2.2：热点互传的 JSON 编解码（全字段快照，按 updatedAt 做 LWW 合并）。
 */
object SyncCodec {

    data class DeviceInfo(val deviceId: String, val name: String, val port: Int)

    data class Snapshot(
        val deviceId: String,
        val deviceName: String,
        val todos: List<TodoItem>,
    )

    fun encodeDevice(deviceId: String, name: String, port: Int): String =
        JSONObject()
            .put("deviceId", deviceId)
            .put("name", name)
            .put("port", port)
            .toString()

    fun decodeDevice(raw: String): DeviceInfo? = runCatching {
        val obj = JSONObject(raw)
        val id = obj.optString("deviceId").trim()
        if (id.isBlank()) return null
        DeviceInfo(
            deviceId = id,
            name = obj.optString("name").ifBlank { "另一台设备" },
            port = obj.optInt("port", ShareService.PORT).takeIf { it in 1..65535 } ?: ShareService.PORT,
        )
    }.getOrNull()

    fun encodeSnapshot(deviceId: String, deviceName: String, todos: List<TodoItem>): String =
        JSONObject()
            .put("protocol", 1)
            .put("deviceId", deviceId)
            .put("deviceName", deviceName)
            .put("todos", JSONArray().apply { todos.forEach { put(todoToJson(it)) } })
            .toString()

    fun decodeSnapshot(raw: String): Snapshot? = runCatching {
        val obj = JSONObject(raw)
        val array = obj.optJSONArray("todos") ?: JSONArray()
        val todos = buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                todoFromJson(item)?.let { add(it) }
            }
        }
        Snapshot(
            deviceId = obj.optString("deviceId"),
            deviceName = obj.optString("deviceName").ifBlank { "另一台设备" },
            todos = todos,
        )
    }.getOrNull()

    fun todoToJson(item: TodoItem): JSONObject = JSONObject().apply {
        put("id", item.id)
        put("title", item.title)
        put("category", item.category.name)
        put("date", item.date ?: JSONObject.NULL)
        put("time", item.time ?: JSONObject.NULL)
        put("priority", item.priority.name)
        put("repeatType", item.repeatType.name)
        put("repeatDetail", item.repeatDetail ?: JSONObject.NULL)
        put("reminderOffsetMinutes", item.reminderOffsetMinutes)
        put("note", item.note ?: JSONObject.NULL)
        put("status", item.status.name)
        put("source", item.source.name)
        put("createdAt", item.createdAt)
        put("updatedAt", item.updatedAt)
        put("completedAt", item.completedAt ?: JSONObject.NULL)
        put("snoozeUntil", item.snoozeUntil ?: JSONObject.NULL)
        put("missedRecall", item.missedRecall)
    }

    fun todoFromJson(obj: JSONObject): TodoItem? {
        val title = obj.optString("title").trim()
        if (title.isBlank()) return null
        val id = obj.optString("id").trim().ifBlank { java.util.UUID.randomUUID().toString() }
        return TodoItem(
            id = id,
            title = title,
            category = enumOrDefault(obj.optString("category"), TodoCategory.REMINDER),
            date = obj.stringOrNull("date"),
            time = obj.stringOrNull("time"),
            priority = enumOrDefault(obj.optString("priority"), Priority.MEDIUM),
            repeatType = enumOrDefault(obj.optString("repeatType"), com.todoforce.app.data.model.RepeatType.NONE),
            repeatDetail = obj.stringOrNull("repeatDetail"),
            reminderOffsetMinutes = obj.optInt("reminderOffsetMinutes", 0),
            note = obj.stringOrNull("note"),
            status = enumOrDefault(obj.optString("status"), TodoStatus.PENDING),
            source = enumOrDefault(obj.optString("source"), TodoSource.MANUAL),
            createdAt = obj.optLong("createdAt", 0L),
            updatedAt = obj.optLong("updatedAt", 0L),
            completedAt = obj.longOrNull("completedAt"),
            snoozeUntil = obj.longOrNull("snoozeUntil"),
            missedRecall = obj.optBoolean("missedRecall", false),
        )
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String, default: T): T =
        enumValues<T>().firstOrNull { it.name == raw } ?: default

    private fun JSONObject.stringOrNull(key: String): String? =
        if (has(key) && !isNull(key)) optString(key) else null

    private fun JSONObject.longOrNull(key: String): Long? =
        if (has(key) && !isNull(key)) optLong(key) else null
}
