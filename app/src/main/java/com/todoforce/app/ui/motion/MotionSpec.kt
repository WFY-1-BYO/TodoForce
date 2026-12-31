package com.todoforce.app.ui.motion

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext

/** 三段转场共用的弹簧参数（与 motion-lab 的物理模型一致）。 */
data class MotionSpring(
    val dampingRatio: Float,
    val stiffness: Float,
    val visibilityThreshold: Float = 0.004f,
)

enum class MotionKind { SHEET, PUSH, FLIP }

/**
 * 统一动效规格：
 * - 标准：抽纸 spring(1.0, 560) / 右推 spring(1.0, 650) / 翻转 spring(0.8, 320)
 * - 降级：约 150ms 纯淡入 spring(1.0, 4200)
 * 所有动效参数只留在 UI 层，不进入闹钟注册与数据库写入路径。
 */
data class MotionConfig(
    val reduced: Boolean = false,
    val sheetSpring: MotionSpring = MotionSpring(1.0f, 560f, 0.004f),
    val pushSpring: MotionSpring = MotionSpring(1.0f, 650f, 0.004f),
    val flipSpring: MotionSpring = MotionSpring(0.8f, 320f, 0.005f),
    val reducedSpring: MotionSpring = MotionSpring(1.0f, 4200f, 0.001f),
    val crossfadeMs: Int = 110,
    val microMs: Int = 150,
    val deleteMs: Int = 180,
    val calendarMs: Int = 180,
) {
    fun springFor(kind: MotionKind): MotionSpring = if (reduced) {
        reducedSpring
    } else {
        when (kind) {
            MotionKind.SHEET -> sheetSpring
            MotionKind.PUSH -> pushSpring
            MotionKind.FLIP -> flipSpring
        }
    }

    fun animationSpecFor(kind: MotionKind): SpringSpec<Float> {
        val spec = springFor(kind)
        return spring(
            dampingRatio = spec.dampingRatio,
            stiffness = spec.stiffness,
            visibilityThreshold = spec.visibilityThreshold,
        )
    }
}

/**
 * 动效降级原因（枚举顺序即展示顺序）。
 * V2.6：省电 / 超级省电模式不再降级动效——优美动效是 App 体验的一部分；
 * 仅「应用内减少动效开关」「低内存设备」「系统动画缩放为 0」三档保留。
 */
enum class MotionReason(val label: String) {
    APP_TOGGLE("应用内「减少动效」开关"),
    LOW_RAM("低内存设备"),
    ANIMATOR_SCALE_ZERO("系统动画缩放为 0"),
}

/** V2.5 B6：动效决策——是否降级 + 命中原因集合，可在设置页直接展示。 */
data class MotionDecision(
    val reduced: Boolean = false,
    val reasons: Set<MotionReason> = emptySet(),
) {
    /** 设置页一行摘要："标准" 或 "降级（原因：…）"。 */
    fun summary(): String {
        if (!reduced) return "标准"
        val ordered = MotionReason.entries.filter { it in reasons }
        return if (ordered.isEmpty()) "降级" else "降级（原因：${ordered.joinToString("、") { it.label }}）"
    }
}

/**
 * 降级判定：应用内开关 / 低内存设备 / 系统动画缩放为 0（取或）。
 * 省电 / 超级省电模式保留完整动效，因此 powerSave 参数仅为兼容旧调用保留、不参与判定。
 */
object MotionPolicy {
    fun shouldReduce(
        appReduced: Boolean,
        powerSave: Boolean,
        lowRam: Boolean,
        animatorScale: Float,
    ): Boolean = decide(appReduced, powerSave, lowRam, animatorScale).reduced

    /** 返回降级决策与原因集合；powerSave 不再触发降级（V2.6 需求变更）。 */
    fun decide(
        appReduced: Boolean,
        powerSave: Boolean,
        lowRam: Boolean,
        animatorScale: Float,
    ): MotionDecision {
        // powerSave 故意不参与：省电/超级省电模式下仍保持完整、优美的动效
        val reasons = buildSet {
            if (appReduced) add(MotionReason.APP_TOGGLE)
            if (lowRam) add(MotionReason.LOW_RAM)
            if (animatorScale == 0f) add(MotionReason.ANIMATOR_SCALE_ZERO)
        }
        return MotionDecision(reduced = reasons.isNotEmpty(), reasons = reasons)
    }

    /** 读取当前系统侧降级原因（不含应用内开关）；不再读取省电模式。 */
    fun systemDecision(context: Context): MotionDecision {
        val lowRam = runCatching {
            (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true
        }.getOrDefault(false)
        val scale = runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
        }.getOrDefault(1f)
        return decide(false, false, lowRam, scale)
    }

    fun systemReduce(context: Context): Boolean = systemDecision(context).reduced
}

/**
 * 共享圆转场的可配置起点节点：当前为倒数日徽章（34dp），
 * 后续若增加个人中心头像，只需替换传入的节点，不需要改动动画代码。
 */
data class MotionCircleNode(
    val id: String,
    val bounds: Rect,
    val label: String,
)

/** 松手判定阈值（进度 0..1，速度 进度/秒）。 */
object MotionThresholds {
    const val SHEET_DISMISS_PROGRESS = 0.26f
    const val PUSH_DISMISS_PROGRESS = 0.34f
    const val DISMISS_VELOCITY = 0.35f

    fun dismissSheet(progress: Float, velocity: Float): Boolean =
        progress > SHEET_DISMISS_PROGRESS || velocity > DISMISS_VELOCITY

    fun dismissPush(progress: Float, velocity: Float): Boolean =
        progress > PUSH_DISMISS_PROGRESS || velocity > DISMISS_VELOCITY
}

val LocalMotionSpec = staticCompositionLocalOf { MotionConfig() }

/**
 * 监听系统动画缩放变化，合并应用内「减少动效」开关，返回完整决策（含原因）。
 * V2.6：省电/超级省电模式不参与降级，故不再监听 ACTION_POWER_SAVE_MODE_CHANGED。
 */
@Composable
fun rememberMotionDecision(appReduced: Boolean): MotionDecision {
    val context = LocalContext.current
    var systemDecision by remember { mutableStateOf(MotionPolicy.systemDecision(context)) }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                systemDecision = MotionPolicy.systemDecision(context)
            }
        }
        val filter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        // 保留监听仅为在省电状态变化时重算（结果仍不因省电降级）；不影响动效
        runCatching { context.registerReceiver(receiver, filter) }

        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                systemDecision = MotionPolicy.systemDecision(context)
            }
        }
        runCatching {
            context.contentResolver.registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
                false,
                observer,
            )
        }

        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
            runCatching { context.contentResolver.unregisterContentObserver(observer) }
        }
    }

    return remember(appReduced, systemDecision) {
        val reasons = systemDecision.reasons.toMutableSet()
        if (appReduced) reasons += MotionReason.APP_TOGGLE
        MotionDecision(reduced = reasons.isNotEmpty(), reasons = reasons)
    }
}

/**
 * 监听系统动画缩放变化，合并应用内「减少动效」开关。
 * 任意条件命中时，三段转场统一走降级规格；省电 / 超级省电模式不触发降级。
 */
@Composable
fun rememberMotionConfig(appReduced: Boolean): MotionConfig {
    val decision = rememberMotionDecision(appReduced)
    return remember(decision) { MotionConfig(reduced = decision.reduced) }
}
