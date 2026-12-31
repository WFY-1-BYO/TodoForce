package com.todoforce.app.alarm

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.util.Log
import com.todoforce.app.TodoForceApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * V2.5 F4b：周期对账（15 分钟最短周期）——进程被杀后的兜底自愈。
 * 只在「还有 PENDING 待办、但库里没有任何 SCHEDULED 闹钟」时才重排 + 扫描。
 * 受 ROM 后台限制，可能被延迟，只是兜底，不算「准时」。
 */
class ReconcileJobService : JobService() {

    override fun onStartJob(params: JobParameters): Boolean {
        val app = applicationContext as? TodoForceApp
        if (app == null) {
            jobFinished(params, false)
            return false
        }
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                SelfHeal.reconcile(app.container, this@ReconcileJobService, AlarmTraceStore.SOURCE_RESCHEDULE)
            } catch (e: Exception) {
                Log.e("ReconcileJob", "reconcile failed", e)
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = false

    companion object {
        const val JOB_ID = 2501
        const val PERIOD_MS = 15 * 60 * 1000L

        /** 幂等调度：已存在挂起任务时不再重复提交；使用 setPersisted 跨重启保留。 */
        fun schedule(context: Context) {
            val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            if (scheduler.getPendingJob(JOB_ID) != null) return
            val component = ComponentName(context.applicationContext, ReconcileJobService::class.java)
            val job = JobInfo.Builder(JOB_ID, component)
                .setPeriodic(PERIOD_MS)
                .setPersisted(true)
                .build()
            runCatching { scheduler.schedule(job) }
                .onFailure { Log.w("ReconcileJob", "schedule failed", it) }
        }
    }
}
