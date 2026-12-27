package com.todoforce.app.alarm

import android.util.Log
import com.todoforce.app.di.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 应用启动时（含被系统回收后冷启）的补响检查（T4）。
 * 过期 PENDING → 标记 MISSED（missedRecall=true）并立刻全屏循环响铃。
 */
object MissedRecallGate {

    fun scanOnAppStart(container: AppContainer, onMissed: (() -> Unit)? = null) {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val missed = container.coordinator.scanMissed()
                Log.i("MissedRecallGate", "startup scan missed=${missed.size}")
                if (missed.isNotEmpty()) onMissed?.invoke()
            } catch (e: Exception) {
                Log.e("MissedRecallGate", "scan failed", e)
            }
        }
    }
}
