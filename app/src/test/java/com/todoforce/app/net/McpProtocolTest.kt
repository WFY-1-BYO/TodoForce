package com.todoforce.app.net

import com.todoforce.app.data.model.Priority
import com.todoforce.app.data.model.TodoItem
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** N5：MCP JSON-RPC 协议（initialize / tools/list / tools/call）。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class McpProtocolTest {

    private val todos = listOf(
        TodoItem(title = "交材料", date = "2026-12-30", time = "15:30", priority = Priority.HIGH),
        TodoItem(title = "买牛奶"),
    )

    private fun handle(body: String, created: MutableList<TodoItem> = mutableListOf()): String? =
        McpProtocol.handle(
            body = body,
            listTodos = { limit -> todos.take(limit) },
            createTodo = { title, date, time, priority ->
                TodoItem(title = title, date = date, time = time, priority = priority)
                    .also { created += it }
            },
        )

    @Test
    fun `initialize returns protocol version`() {
        val response = handle("""{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}""")!!
        val json = JSONObject(response)
        assertEquals("2.0", json.getString("jsonrpc"))
        assertEquals(1, json.getInt("id"))
        assertEquals("todoforce", json.getJSONObject("result").getJSONObject("serverInfo").getString("name"))
    }

    @Test
    fun `tools list exposes two tools`() {
        val response = handle("""{"jsonrpc":"2.0","id":2,"method":"tools/list"}""")!!
        val tools = JSONObject(response).getJSONObject("result").getJSONArray("tools")
        assertEquals(2, tools.length())
        assertEquals("list_todos", tools.getJSONObject(0).getString("name"))
        assertEquals("create_todo", tools.getJSONObject(1).getString("name"))
    }

    @Test
    fun `tools call list todos returns readable text`() {
        val response = handle(
            """{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"list_todos","arguments":{"limit":10}}}"""
        )!!
        val text = JSONObject(response).getJSONObject("result")
            .getJSONArray("content").getJSONObject(0).getString("text")
        assertTrue(text.contains("交材料"))
        assertTrue(text.contains("2026-12-30 15:30"))
    }

    @Test
    fun `tools call create todo creates item`() {
        val created = mutableListOf<TodoItem>()
        val response = handle(
            """{"jsonrpc":"2.0","id":4,"method":"tools/call","params":{"name":"create_todo","arguments":{"title":"写周报","date":"2026-12-31","time":"09:00","priority":"HIGH"}}}""",
            created,
        )!!
        assertEquals(1, created.size)
        assertEquals("写周报", created.first().title)
        assertEquals(Priority.HIGH, created.first().priority)
        val text = JSONObject(response).getJSONObject("result")
            .getJSONArray("content").getJSONObject(0).getString("text")
        assertTrue(text.contains("已创建"))
    }

    @Test
    fun `create todo without title returns error`() {
        val response = handle(
            """{"jsonrpc":"2.0","id":5,"method":"tools/call","params":{"name":"create_todo","arguments":{}}}"""
        )!!
        assertTrue(JSONObject(response).has("error"))
    }

    @Test
    fun `notification without id returns null`() {
        assertNull(handle("""{"jsonrpc":"2.0","method":"notifications/initialized"}"""))
    }

    @Test
    fun `unknown method returns json rpc error`() {
        val response = handle("""{"jsonrpc":"2.0","id":6,"method":"nope"}""")!!
        assertEquals(-32601, JSONObject(response).getJSONObject("error").getInt("code"))
    }
}
