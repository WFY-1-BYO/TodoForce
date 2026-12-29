package com.todoforce.app.net

import com.todoforce.app.data.model.Priority
import com.todoforce.app.data.model.TodoItem
import com.todoforce.app.data.model.TodoStatus
import org.json.JSONArray
import org.json.JSONObject

/**
 * N5：MCP（Model Context Protocol）最小实现，JSON-RPC 2.0 over HTTP。
 * 只暴露两个工具，让外部 AI（DeepSeek / Harness / WorkBuddy 等）能读取与创建待办：
 *  - list_todos
 *  - create_todo
 *
 * 纯函数，便于单测；数据读写通过回调注入。
 */
object McpProtocol {

    const val PROTOCOL_VERSION = "2024-11-05"

    fun toolList(): JSONArray = JSONArray().apply {
        put(
            JSONObject().apply {
                put("name", "list_todos")
                put("description", "列出 TodoForce 中的待办（含日期、时间、优先级、状态）")
                put("inputSchema", JSONObject().apply {
                    put("type", "object")
                    put("properties", JSONObject().apply {
                        put("limit", JSONObject().apply {
                            put("type", "integer")
                            put("description", "最多返回多少条，默认 50")
                        })
                    })
                })
            }
        )
        put(
            JSONObject().apply {
                put("name", "create_todo")
                put("description", "在 TodoForce 中新建一条待办")
                put("inputSchema", JSONObject().apply {
                    put("type", "object")
                    put(
                        "required",
                        JSONArray().apply { put("title") },
                    )
                    put("properties", JSONObject().apply {
                        put("title", JSONObject().apply {
                            put("type", "string")
                            put("description", "任务名")
                        })
                        put("date", JSONObject().apply {
                            put("type", "string")
                            put("description", "日期 yyyy-MM-dd，可空")
                        })
                        put("time", JSONObject().apply {
                            put("type", "string")
                            put("description", "时间 HH:mm，可空（空=全天）")
                        })
                        put("priority", JSONObject().apply {
                            put("type", "string")
                            put("enum", JSONArray().apply { put("HIGH"); put("MEDIUM"); put("LOW") })
                            put("description", "优先级，默认 MEDIUM")
                        })
                    })
                })
            }
        )
    }

    /** 待办列表转 MCP 文本内容。 */
    fun todosAsText(todos: List<TodoItem>): String {
        if (todos.isEmpty()) return "当前没有待办"
        return todos.mapIndexed { index, item ->
            val date = item.date ?: "无日期"
            val time = item.time ?: "全天"
            val status = when (item.status) {
                TodoStatus.COMPLETED -> "已完成"
                TodoStatus.SNOOZED -> "已稍后"
                TodoStatus.MISSED -> "已错过"
                else -> "未完成"
            }
            "${index + 1}. [$status] $date $time ${item.priority.name} ${item.title}"
        }.joinToString("\n")
    }

    fun todoToJson(item: TodoItem): JSONObject = JSONObject().apply {
        put("id", item.id)
        put("title", item.title)
        put("date", item.date ?: JSONObject.NULL)
        put("time", item.time ?: JSONObject.NULL)
        put("priority", item.priority.name)
        put("status", item.status.name)
        put("repeatType", item.repeatType.name)
        put("note", item.note ?: JSONObject.NULL)
    }

    /**
     * 处理一条 JSON-RPC 请求。
     * @return 响应 JSON；通知（无 id）返回 null，调用方回 202。
     */
    fun handle(
        body: String,
        listTodos: (limit: Int) -> List<TodoItem>,
        createTodo: (title: String, date: String?, time: String?, priority: Priority) -> TodoItem?,
    ): String? {
        val request = runCatching { JSONObject(body) }.getOrNull()
            ?: return errorResponse(null, -32700, "parse error")
        val id = if (request.has("id") && !request.isNull("id")) request.get("id") else null
        val method = request.optString("method")
        if (id == null) return null

        return when (method) {
            "initialize" -> resultResponse(
                id,
                JSONObject().apply {
                    put("protocolVersion", PROTOCOL_VERSION)
                    put("capabilities", JSONObject().apply {
                        put("tools", JSONObject())
                    })
                    put("serverInfo", JSONObject().apply {
                        put("name", "todoforce")
                        put("version", "2.2.0")
                    })
                },
            )

            "tools/list" -> resultResponse(
                id,
                JSONObject().apply { put("tools", toolList()) },
            )

            "ping" -> resultResponse(id, JSONObject())

            "tools/call" -> {
                val params = request.optJSONObject("params") ?: JSONObject()
                val name = params.optString("name")
                val args = params.optJSONObject("arguments") ?: JSONObject()
                when (name) {
                    "list_todos" -> {
                        val limit = args.optInt("limit", 50).coerceIn(1, 200)
                        val todos = listTodos(limit)
                        resultResponse(id, textResult(todosAsText(todos)))
                    }

                    "create_todo" -> {
                        val title = args.optString("title").trim()
                        if (title.isBlank()) {
                            errorResponse(id, -32602, "title 不能为空")
                        } else {
                            val priority = runCatching {
                                Priority.valueOf(args.optString("priority", "MEDIUM").uppercase())
                            }.getOrDefault(Priority.MEDIUM)
                            val created = createTodo(
                                title,
                                args.optString("date").takeIf { it.isNotBlank() && it != "null" },
                                args.optString("time").takeIf { it.isNotBlank() && it != "null" },
                                priority,
                            )
                            if (created == null) {
                                errorResponse(id, -32603, "创建失败")
                            } else {
                                resultResponse(
                                    id,
                                    textResult("已创建：${created.title}（${created.date ?: "无日期"} ${created.time ?: "全天"}）"),
                                )
                            }
                        }
                    }

                    else -> errorResponse(id, -32602, "未知工具：$name")
                }
            }

            else -> errorResponse(id, -32601, "method not found: $method")
        }
    }

    private fun textResult(text: String): JSONObject = JSONObject().apply {
        put(
            "content",
            JSONArray().apply {
                put(JSONObject().apply {
                    put("type", "text")
                    put("text", text)
                })
            },
            )
        put("isError", false)
    }

    private fun resultResponse(id: Any, result: JSONObject): String = JSONObject().apply {
        put("jsonrpc", "2.0")
        put("id", id)
        put("result", result)
    }.toString()

    private fun errorResponse(id: Any?, code: Int, message: String): String = JSONObject().apply {
        put("jsonrpc", "2.0")
        put("id", id ?: JSONObject.NULL)
        put("error", JSONObject().apply {
            put("code", code)
            put("message", message)
        })
    }.toString()
}
