package com.todoforce.app.alarm

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * V2.5 可观测性：单条提醒链路的时间记录。
 * 计划时间 triggerAt → 实际 set 时刻 scheduledAt / 使用 API → 到达时刻 arrivedAt → 响铃时刻 ringStartedAt。
 * 只用于诊断与设置页「提醒诊断」卡，不进入 Room / Alarm 注册语义。
 */
data class AlarmTrace(
    val todoId: String,
    val title: String,
    val triggerAt: Long,
    val scheduledAt: Long,
    val api: String,
    val arrivedAt: Long? = null,
    val ringStartedAt: Long? = null,
    val source: String = AlarmTraceStore.SOURCE_SCHEDULE,
)

/** AlarmTrace 的 JSON 编解码（存 DataStore 字符串）。 */
object AlarmTraceCodec {

    fun encode(traces: List<AlarmTrace>): String {
        val array = JSONArray()
        traces.forEach { trace ->
            val obj = JSONObject()
            obj.put("todoId", trace.todoId)
            obj.put("title", trace.title)
            obj.put("triggerAt", trace.triggerAt)
            obj.put("scheduledAt", trace.scheduledAt)
            obj.put("api", trace.api)
            obj.put("arrivedAt", trace.arrivedAt?.let { it } ?: JSONObject.NULL)
            obj.put("ringStartedAt", trace.ringStartedAt?.let { it } ?: JSONObject.NULL)
            obj.put("source", trace.source)
            array.put(obj)
        }
        return array.toString()
    }

    fun decode(raw: String?): List<AlarmTrace> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    add(
                        AlarmTrace(
                            todoId = obj.optString("todoId"),
                            title = obj.optString("title"),
                            triggerAt = obj.optLong("triggerAt"),
                            scheduledAt = obj.optLong("scheduledAt"),
                            api = obj.optString("api"),
                            arrivedAt = if (obj.isNull("arrivedAt")) null else obj.optLong("arrivedAt"),
                            ringStartedAt = if (obj.isNull("ringStartedAt")) null else obj.optLong("ringStartedAt"),
                            source = obj.optString("source").ifBlank { AlarmTraceStore.SOURCE_SCHEDULE },
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}

/** 环形缓冲与更新规则（纯函数，便于单测）。 */
object AlarmTraceRules {

    const val MAX_TRACES = 50

    fun append(
        traces: List<AlarmTrace>,
        trace: AlarmTrace,
        max: Int = MAX_TRACES,
    ): List<AlarmTrace> = (traces + trace).takeLast(max.coerceAtLeast(1))

    /** 同一 (todoId, triggerAt) 且尚未到达的记录，重设时原地更新，避免重排刷屏。 */
    fun upsertScheduled(
        traces: List<AlarmTrace>,
        trace: AlarmTrace,
        max: Int = MAX_TRACES,
    ): List<AlarmTrace> {
        val index = traces.indexOfLast {
            it.todoId == trace.todoId && it.triggerAt == trace.triggerAt && it.arrivedAt == null
        }
        if (index < 0) return append(traces, trace, max)
        return traces.toMutableList().also {
            val old = it[index]
            it[index] = trace.copy(arrivedAt = old.arrivedAt, ringStartedAt = old.ringStartedAt)
        }.takeLast(max)
    }

    /** 到达埋点：更新已有计划记录；找不到（升级前已注册/记录被挤出）则补一条到达记录。 */
    fun markArrived(
        traces: List<AlarmTrace>,
        todoId: String,
        title: String,
        triggerAt: Long,
        arrivedAt: Long,
        max: Int = MAX_TRACES,
    ): List<AlarmTrace> {
        val index = traces.indexOfLast {
            it.todoId == todoId && (triggerAt <= 0L || it.triggerAt == triggerAt)
        }
        if (index >= 0) {
            return traces.toMutableList().also {
                val old = it[index]
                it[index] = old.copy(
                    arrivedAt = old.arrivedAt ?: arrivedAt,
                    triggerAt = if (old.triggerAt <= 0L && triggerAt > 0L) triggerAt else old.triggerAt,
                    title = old.title.ifBlank { title },
                )
            }.takeLast(max)
        }
        return append(
            traces,
            AlarmTrace(
                todoId = todoId,
                title = title.ifBlank { "待办提醒" },
                triggerAt = triggerAt,
                scheduledAt = 0L,
                api = AlarmTraceStore.API_UNKNOWN,
                arrivedAt = arrivedAt,
                source = AlarmTraceStore.SOURCE_UNKNOWN,
            ),
            max,
        )
    }

    /** 响铃埋点：优先匹配同一 triggerAt 的记录，其次匹配该待办最新记录。 */
    fun markRingStarted(
        traces: List<AlarmTrace>,
        todoId: String,
        title: String,
        triggerAt: Long?,
        ringStartedAt: Long,
        max: Int = MAX_TRACES,
    ): List<AlarmTrace> {
        var index = traces.indexOfLast {
            it.todoId == todoId && (triggerAt == null || it.triggerAt == triggerAt)
        }
        if (index < 0 && triggerAt != null) {
            index = traces.indexOfLast { it.todoId == todoId && it.arrivedAt != null }
        }
        if (index >= 0) {
            return traces.toMutableList().also {
                it[index] = it[index].copy(ringStartedAt = ringStartedAt)
            }.takeLast(max)
        }
        // 空 todoId（如专注倒计时收尾/立即测试）没有计划记录时不额外制造噪声
        if (todoId.isBlank()) return traces
        return append(
            traces,
            AlarmTrace(
                todoId = todoId,
                title = title.ifBlank { "待办提醒" },
                triggerAt = triggerAt ?: 0L,
                scheduledAt = 0L,
                api = AlarmTraceStore.API_UNKNOWN,
                ringStartedAt = ringStartedAt,
                source = AlarmTraceStore.SOURCE_UNKNOWN,
            ),
            max,
        )
    }

    /** 补发记录：不是系统闹钟到达，而是 App 启动/开机补响，没有 arrivedAt。 */
    fun fallbackTrace(
        todoId: String,
        title: String,
        triggerAt: Long,
        source: String,
    ): AlarmTrace = AlarmTrace(
        todoId = todoId,
        title = title,
        triggerAt = triggerAt,
        scheduledAt = 0L,
        api = AlarmTraceStore.API_NONE,
        arrivedAt = null,
        ringStartedAt = null,
        source = source,
    )
}

/**
 * 诊断记录存储：DataStore 存 JSON 环形数组（最多 50 条）。
 * 写入一律后台 IO 异步执行，不阻塞闹钟注册与响铃链路；同时输出统一 TAG `TodoForceAlarm` 的 logcat。
 */
private val Context.alarmTraceDataStore: DataStore<Preferences> by preferencesDataStore(name = "todoforce_alarm_trace")

class AlarmTraceStore internal constructor(
    private val dataStore: DataStore<Preferences>,
    private val ioScope: CoroutineScope,
) {

    private val key = stringPreferencesKey("alarm_traces_json")

    /** 供设置页观察最近记录。 */
    val tracesFlow: Flow<List<AlarmTrace>> = dataStore.data
        .catch { emit(emptyPreferences()) }
        .map { AlarmTraceCodec.decode(it[key]) }

    suspend fun traces(): List<AlarmTrace> = tracesFlow.first()

    /** 测试/重置用。 */
    suspend fun clear() {
        dataStore.edit { it.remove(key) }
    }

    private suspend fun mutate(transform: (List<AlarmTrace>) -> List<AlarmTrace>) {
        dataStore.edit { prefs ->
            val current = AlarmTraceCodec.decode(prefs[key])
            val next = transform(current)
            prefs[key] = AlarmTraceCodec.encode(next)
        }
    }

    /** 调度埋点：AndroidAlarmGateway.set 成功设置系统闹钟后调用。 */
    fun recordScheduledAsync(
        todoId: String,
        title: String,
        triggerAt: Long,
        scheduledAt: Long,
        api: String,
        source: String,
    ) {
        Log.d(
            TAG,
            "set id=$todoId triggerAt=${formatClock(triggerAt)} api=$api source=$source",
        )
        val trace = AlarmTrace(
            todoId = todoId,
            title = title,
            triggerAt = triggerAt,
            scheduledAt = scheduledAt,
            api = api,
            source = source,
        )
        ioScope.launch {
            runCatching { mutate { AlarmTraceRules.upsertScheduled(it, trace) } }
                .onFailure { Log.e(TAG, "persist set trace failed", it) }
        }
    }

    /** 到达埋点：AlarmReceiver.onReceive 第一行调用。 */
    fun recordArrivedAsync(
        todoId: String,
        title: String,
        triggerAt: Long,
        arrivedAt: Long,
    ) {
        val deltaMs = if (triggerAt > 0L) arrivedAt - triggerAt else 0L
        Log.d(
            TAG,
            "arrive id=$todoId triggerAt=${formatClock(triggerAt)} at=${formatClock(arrivedAt)} deltaMs=$deltaMs",
        )
        ioScope.launch {
            runCatching {
                mutate {
                    AlarmTraceRules.markArrived(it, todoId, title, triggerAt, arrivedAt)
                }
            }.onFailure { Log.e(TAG, "persist arrive trace failed", it) }
        }
    }

    /** 响铃埋点：ReminderService.onStartCommand（startForegroundInternal 之前）调用。 */
    fun recordRingStartedAsync(
        todoId: String,
        title: String,
        triggerAt: Long?,
        ringStartedAt: Long,
    ) {
        Log.d(TAG, "ringStarted id=$todoId at=${formatClock(ringStartedAt)}")
        ioScope.launch {
            runCatching {
                mutate {
                    AlarmTraceRules.markRingStarted(it, todoId, title, triggerAt, ringStartedAt)
                }
            }.onFailure { Log.e(TAG, "persist ringStarted trace failed", it) }
        }
    }

    /** 补发埋点：MissedRecallGate / BootReceiver 补响错过提醒时调用。 */
    fun recordFallbackAsync(
        todoId: String,
        title: String,
        triggerAt: Long,
        at: Long,
        source: String,
    ) {
        Log.d(TAG, "fallback source=$source todoId=$todoId at=${formatClock(at)}")
        val trace = AlarmTraceRules.fallbackTrace(todoId, title, triggerAt, source)
        ioScope.launch {
            runCatching { mutate { AlarmTraceRules.append(it, trace) } }
                .onFailure { Log.e(TAG, "persist fallback trace failed", it) }
        }
    }

    companion object {
        /** logcat 统一 TAG（用户可用 `adb logcat -s TodoForceAlarm` 抓取）。 */
        const val TAG = "TodoForceAlarm"

        const val MAX_TRACES = AlarmTraceRules.MAX_TRACES

        const val API_ALARM_CLOCK = "ALARM_CLOCK"
        const val API_EXACT_ALLOW_WHILE_IDLE = "EXACT_ALLOW_WHILE_IDLE"
        const val API_ALLOW_WHILE_IDLE = "ALLOW_WHILE_IDLE"
        const val API_NONE = "NONE"
        const val API_UNKNOWN = "UNKNOWN"

        const val SOURCE_SCHEDULE = "SCHEDULE"
        const val SOURCE_RESCHEDULE = "RESCHEDULE"
        const val SOURCE_BOOT = "BOOT"
        const val SOURCE_APP_START = "APP_START"
        const val SOURCE_MISSED_FALLBACK = "MISSED_FALLBACK"
        const val SOURCE_UNKNOWN = "UNKNOWN"

        /** 单线程顺序写，保证「调度 → 到达 → 响铃」更新顺序与调用顺序一致。 */
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

        fun get(context: Context): AlarmTraceStore =
            AlarmTraceStore(context.applicationContext.alarmTraceDataStore, scope)

        // ---- 展示格式化（设置页提醒诊断卡 / 单测用） ----

        private val CLOCK_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")
        private val MINUTE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

        fun formatClock(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
            if (millis <= 0L) return "--:--:--"
            return Instant.ofEpochMilli(millis).atZone(zone).format(CLOCK_FMT)
        }

        fun formatMinute(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
            if (millis <= 0L) return "--:--"
            return Instant.ofEpochMilli(millis).atZone(zone).format(MINUTE_FMT)
        }

        /** 到达相对计划的偏差，例如 `+67s`；未到达时返回 null。 */
        fun formatDelta(triggerAt: Long, arrivedAt: Long?): String? {
            if (arrivedAt == null || triggerAt <= 0L) return null
            val seconds = ((arrivedAt - triggerAt) / 1000.0).roundToLong()
            return if (seconds >= 0) "+${seconds}s" else "${seconds}s"
        }

        fun sourceLabel(source: String): String = when (source) {
            SOURCE_SCHEDULE -> "SCHEDULE 新建/保存调度"
            SOURCE_RESCHEDULE -> "RESCHEDULE 重新调度"
            SOURCE_BOOT -> "BOOT 开机/时间变更重排"
            SOURCE_APP_START -> "APP_START 补发（冷启动）"
            SOURCE_MISSED_FALLBACK -> "MISSED_FALLBACK 错过补发"
            else -> source.ifBlank { "UNKNOWN" }
        }
    }
}
