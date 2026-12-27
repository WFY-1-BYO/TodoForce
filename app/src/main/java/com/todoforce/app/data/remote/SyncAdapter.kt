package com.todoforce.app.data.remote

import com.todoforce.app.data.model.TodoItem

/**
 * 同步占位（PRD 要求预留 SyncAdapter 接口，MVP 单机空实现）。
 */
interface SyncAdapter {
    suspend fun pull(): List<TodoItem>
    suspend fun push(items: List<TodoItem>)
}

class NoopSyncAdapter : SyncAdapter {
    override suspend fun pull(): List<TodoItem> = emptyList()
    override suspend fun push(items: List<TodoItem>) = Unit
}
