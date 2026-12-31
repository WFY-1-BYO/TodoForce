package com.todoforce.app.alarm

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * V2.5 F1：到点处理必须「先响铃、后落库」。
 * 验证：响铃/全屏页在落库之前同步发起；落库在协程里异步执行，即使慢/失败也不影响响铃。
 */
class AlarmFireHandlerTest {

    private fun handler(
        scope: CoroutineScope,
        order: MutableList<String>,
        ringThrows: Boolean = false,
        persist: suspend (String) -> Unit = { order += "persist:$it" },
        onFinished: () -> Unit = {},
    ) = AlarmFireHandler(
        ring = { _, _, _, _ ->
            order += "ring"
            if (ringThrows) throw IllegalStateException("startForeground failed")
        },
        showFullScreen = { _, _, _ -> order += "fullscreen" },
        persist = persist,
        scope = scope,
        onFinished = onFinished,
    )

    @Test
    fun `ring and full screen start before any database write`() = runTest {
        val order = mutableListOf<String>()
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val h = handler(scope, order)

        h.dispatch(
            todoId = "todo-1",
            alarmId = "alarm-1",
            title = "交作业",
            timeText = "13:44",
            triggerAt = 1_700_000_000_000L,
        )

        // 同步阶段：响铃与全屏页已发起，落库尚未开始（证明不阻塞响铃）
        assertEquals(listOf("ring", "fullscreen"), order)

        advanceUntilIdle()
        assertEquals(listOf("ring", "fullscreen", "persist:alarm-1"), order)
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
    }

    @Test
    fun `slow database write does not block ringing`() = runTest {
        val order = mutableListOf<String>()
        val gate = CompletableDeferred<Unit>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val h = handler(
            scope = scope,
            order = order,
            persist = {
                order += "persist-started:$it"
                gate.await()
                order += "persist-done:$it"
            },
        )

        h.dispatch("todo-2", "alarm-2", "标题", "13:44", 0L)

        // 落库卡住期间：响铃和全屏页已发起，且落库尚未完成
        assertEquals("ring", order[0])
        assertEquals("fullscreen", order[1])
        assertTrue("persist-done:alarm-2" !in order)

        gate.complete(Unit)
        val deadline = System.currentTimeMillis() + 3_000L
        while ("persist-done:alarm-2" !in order && System.currentTimeMillis() < deadline) {
            Thread.sleep(10L)
        }
        assertTrue(order.indexOf("ring") < order.indexOf("persist-started:alarm-2"))
        assertTrue("persist-done:alarm-2" in order)
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
    }

    @Test
    fun `database failure is swallowed and finish still fires`() = runTest {
        val order = mutableListOf<String>()
        var finished = 0
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val h = handler(
            scope = scope,
            order = order,
            persist = { throw IllegalStateException("db locked") },
            onFinished = { finished++ },
        )

        h.dispatch("todo-3", "alarm-3", "标题", "13:44", 0L)
        advanceUntilIdle()

        assertEquals(listOf("ring", "fullscreen"), order)
        assertEquals(1, finished)
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
    }

    @Test
    fun `ring failure still shows full screen and persists`() = runTest {
        val order = mutableListOf<String>()
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val h = handler(scope, order, ringThrows = true)

        h.dispatch("todo-4", "alarm-4", "标题", "13:44", 0L)
        advanceUntilIdle()

        assertEquals(listOf("ring", "fullscreen", "persist:alarm-4"), order)
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
    }

    @Test
    fun `blank alarm id skips persistence but finishes`() = runTest {
        val order = mutableListOf<String>()
        var finished = 0
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val h = handler(scope, order, onFinished = { finished++ })

        h.dispatch("todo-5", "", "标题", "13:44", 0L)
        advanceUntilIdle()

        assertEquals(listOf("ring", "fullscreen"), order)
        assertEquals(1, finished)
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
    }
}
