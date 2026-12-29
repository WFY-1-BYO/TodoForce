package com.todoforce.app.net

import com.todoforce.app.data.model.Priority
import com.todoforce.app.data.model.TodoItem
import com.todoforce.app.data.repository.TodoRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject

/**
 * N2/N5：局域网 HTTP 路由。
 *  - GET  /            浏览器版待办列表 + 新增表单
 *  - GET  /api/todos   待办 JSON
 *  - POST /api/todos   新建待办（JSON）
 *  - POST /mcp         MCP JSON-RPC（initialize / tools/list / tools/call）
 *  - GET  /health      健康检查
 */
class TodoApi(
    private val repo: TodoRepository,
    private val deviceId: String = "",
    private val deviceName: String = "TodoForce 设备",
    private val port: Int = ShareService.PORT,
) {

    fun handle(method: String, rawPath: String, body: String): HttpResponse {
        val path = rawPath.substringBefore('?').ifBlank { "/" }
        return when {
            method == "GET" && (path == "/" || path == "/index.html") ->
                HttpResponse(200, "text/html; charset=utf-8", htmlPage())

            method == "GET" && path == "/api/todos" ->
                HttpResponse(200, body = listJson().toString())

            method == "POST" && path == "/api/todos" -> createFromJson(body)

            // V2.2：热点互传发现与合并
            method == "GET" && path == "/api/device" ->
                HttpResponse(200, body = SyncCodec.encodeDevice(deviceId, deviceName, port))

            method == "POST" && path == "/api/sync" -> handleSync(body)

            method == "POST" && (path == "/mcp" || path == "/mcp/") -> {
                val response = McpProtocol.handle(
                    body = body,
                    listTodos = { limit -> todos().take(limit) },
                    createTodo = { title, date, time, priority ->
                        create(title, date, time, priority, null)
                    },
                )
                if (response == null) {
                    HttpResponse(202, body = "")
                } else {
                    HttpResponse(200, body = response)
                }
            }

            method == "GET" && path == "/health" -> HttpResponse(200, body = """{"ok":true}""")

            else -> HttpResponse(404, body = """{"error":"not found"}""")
        }
    }

    private fun handleSync(body: String): HttpResponse {
        val snapshot = SyncCodec.decodeSnapshot(body)
            ?: return HttpResponse(400, body = """{"error":"invalid snapshot"}""")
        val merged = runBlocking(Dispatchers.IO) {
            repo.mergeFromPeer(snapshot.todos)
            repo.exportAll()
        }
        return HttpResponse(200, body = SyncCodec.encodeSnapshot(deviceId, deviceName, merged))
    }

    private fun todos(): List<TodoItem> = runBlocking(Dispatchers.IO) {
        repo.observeAll().first()
    }

    private fun create(
        title: String,
        date: String?,
        time: String?,
        priority: Priority,
        note: String?,
    ): TodoItem? = runBlocking(Dispatchers.IO) {
        if (title.isBlank()) return@runBlocking null
        repo.save(
            TodoItem(
                title = title,
                date = date?.takeIf { it.isNotBlank() },
                time = time?.takeIf { it.isNotBlank() },
                priority = priority,
                note = note?.takeIf { it.isNotBlank() },
            )
        )
    }

    private fun listJson(): JSONArray = JSONArray().apply {
        todos().forEach { put(McpProtocol.todoToJson(it)) }
    }

    private fun createFromJson(body: String): HttpResponse {
        val json = runCatching { JSONObject(body) }.getOrNull()
            ?: return HttpResponse(400, body = """{"error":"invalid json"}""")
        val title = json.optString("title").trim()
        if (title.isBlank()) return HttpResponse(400, body = """{"error":"title required"}""")
        val priority = runCatching {
            Priority.valueOf(json.optString("priority", "MEDIUM").uppercase())
        }.getOrDefault(Priority.MEDIUM)
        val item = create(
            title = title,
            date = json.optString("date").takeIf { it.isNotBlank() && it != "null" },
            time = json.optString("time").takeIf { it.isNotBlank() && it != "null" },
            priority = priority,
            note = json.optString("note").takeIf { it.isNotBlank() && it != "null" },
        ) ?: return HttpResponse(500, body = """{"error":"create failed"}""")
        return HttpResponse(201, body = McpProtocol.todoToJson(item).toString())
    }

    private fun htmlPage(): String {
        val rows = todos().joinToString("") { item ->
            val date = item.date ?: "无日期"
            val time = item.time ?: "全天"
            val status = if (item.status.name == "COMPLETED") "✔" else "○"
            "<tr><td>$status</td><td>$date</td><td>$time</td><td>${escape(item.title)}</td>" +
                "<td>${item.priority.name}</td></tr>"
        }.ifBlank { "<tr><td colspan=\"5\" class=\"empty\">暂无待办，用上面的表单加一条</td></tr>" }

        return """
<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>TodoForce · 局域网</title>
<style>
 body{font-family:-apple-system,"PingFang SC","Microsoft YaHei",sans-serif;margin:0;background:#F5F8F7;color:#1F2A28}
 header{background:#17A398;color:#fff;padding:16px 20px}
 header h1{margin:0;font-size:18px}
 main{max-width:820px;margin:0 auto;padding:16px}
 .card{background:#fff;border:1px solid #E3EAE8;border-radius:14px;padding:14px;margin-bottom:14px}
 input,select,button{font-size:14px;padding:8px 10px;border-radius:10px;border:1px solid #D7E0DE;margin:4px 6px 4px 0;background:#fff}
 button{background:#17A398;color:#fff;border:none}
 table{width:100%;border-collapse:collapse}
 td{padding:8px 6px;border-bottom:1px solid #EEF3F1;font-size:13px}
 .empty{color:#8A9A98;text-align:center}
 code{background:#EEF3F1;padding:2px 6px;border-radius:6px}
</style>
</head>
<body>
<header><h1>TodoForce · 局域网互传</h1></header>
<main>
 <div class="card">
  <form onsubmit="addTodo(event)">
   <input id="title" placeholder="任务名" required style="width:38%">
   <input id="date" type="date">
   <input id="time" type="time">
   <select id="priority">
    <option value="HIGH">高</option>
    <option value="MEDIUM" selected>中</option>
    <option value="LOW">低</option>
   </select>
   <button type="submit">添加</button>
  </form>
 </div>
 <div class="card">
  <table><tbody>$rows</tbody></table>
 </div>
 <div class="card" style="font-size:12px;color:#5C6B69">
  MCP 端点：<code>/mcp</code>（POST，JSON-RPC：initialize / tools/list / tools/call）<br>
  待办 JSON：<code>/api/todos</code>
 </div>
</main>
<script>
async function addTodo(e){
  e.preventDefault();
  const body={
    title:document.getElementById('title').value,
    date:document.getElementById('date').value,
    time:document.getElementById('time').value,
    priority:document.getElementById('priority').value
  };
  const res=await fetch('/api/todos',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(body)});
  if(res.ok){location.reload()}else{alert('添加失败')}
}
</script>
</body>
</html>
""".trimIndent()
    }

    private fun escape(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
}
