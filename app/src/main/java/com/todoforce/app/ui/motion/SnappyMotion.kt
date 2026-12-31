package com.todoforce.app.ui.motion

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.animation.core.Animatable
import kotlin.math.abs

/**
 * V2.6 动效 token（唯一来源）：iOS Snappy —— spring(duration, bounce = 0.15)，ζ = 0.85。
 * Dock / 顶部按钮 / 规划面板三处全部引用本对象，改一处三处一起变。
 *
 * mass = 1；ω = 6.5 / T；stiffness = ω²；damping = 2ζω。
 * 可见阈值按 e^(-ζωT) 校准，使 Compose 弹簧停稳时长贴近设计时长（见 SnappyMotionTest）。
 */
object SnappyTokens {
    // 按下反馈（独立一段，线性）：80ms 压到 0.93
    const val PRESS_MS = 80
    const val PRESS_SCALE = 0.93f
    const val ICON_ROTATE_DEG = 90f
    const val ICON_SCALE = 1.14f
    const val BRIGHTNESS = 0.92f

    // A. Dock
    const val DOCK_MS = 340
    const val DOCK_ZETA = 0.85f
    const val DOCK_STIFFNESS = 366f
    const val DOCK_THRESHOLD = 0.007f
    const val DOCK_ICON_FROM = 0.90f
    const val DOCK_ICON_OVERSHOOT_MAX = 1.01f

    // B. 顶部按钮回弹
    const val BUTTON_MS = 220
    const val BUTTON_ZETA = 0.85f
    const val BUTTON_STIFFNESS = 873f
    const val BUTTON_THRESHOLD = 0.007f

    // C. 规划面板进入
    const val SHEET_IN_MS = 500
    const val SHEET_IN_ZETA = 0.85f
    const val SHEET_IN_STIFFNESS = 169f
    const val SHEET_IN_THRESHOLD = 0.007f

    // D. 规划面板退出（更短、更硬）
    const val SHEET_OUT_MS = 280
    const val SHEET_OUT_ZETA = 0.90f
    const val SHEET_OUT_STIFFNESS = 539f
    const val SHEET_OUT_THRESHOLD = 0.006f

    // 面板内容错峰
    const val STAGGER_MS = 60
    const val STAGGER_OFFSET_DP = 12
    const val STAGGER_STIFFNESS = 873f

    val dockSpring: SpringSpec<Float> = spring(
        dampingRatio = DOCK_ZETA,
        stiffness = DOCK_STIFFNESS,
        visibilityThreshold = DOCK_THRESHOLD,
    )
    val buttonSpring: SpringSpec<Float> = spring(
        dampingRatio = BUTTON_ZETA,
        stiffness = BUTTON_STIFFNESS,
        visibilityThreshold = BUTTON_THRESHOLD,
    )
    val sheetInSpring: SpringSpec<Float> = spring(
        dampingRatio = SHEET_IN_ZETA,
        stiffness = SHEET_IN_STIFFNESS,
        visibilityThreshold = SHEET_IN_THRESHOLD,
    )
    val sheetOutSpring: SpringSpec<Float> = spring(
        dampingRatio = SHEET_OUT_ZETA,
        stiffness = SHEET_OUT_STIFFNESS,
        visibilityThreshold = SHEET_OUT_THRESHOLD,
    )
    val staggerSpring: SpringSpec<Float> = spring(
        dampingRatio = BUTTON_ZETA,
        stiffness = STAGGER_STIFFNESS,
        visibilityThreshold = BUTTON_THRESHOLD,
    )
    val pressSpec: TweenSpec<Float> = tween(durationMillis = PRESS_MS, easing = LinearEasing)
    val reducedSpec: TweenSpec<Float> = tween(durationMillis = 1, easing = LinearEasing)

    fun clamp01(value: Float): Float = value.coerceIn(0f, 1f)

    /** 按下进度 0..1（clamp，避免弹簧过冲把缩放/颜色带出界）。 */
    fun pressButtonScale(progress: Float, reduced: Boolean): Float =
        if (reduced) 1f else 1f - (1f - PRESS_SCALE) * clamp01(progress)

    fun pressIconRotation(progress: Float, reduced: Boolean): Float =
        if (reduced) 0f else ICON_ROTATE_DEG * clamp01(progress)

    fun pressIconScale(progress: Float, reduced: Boolean): Float =
        if (reduced) 1f else 1f + (ICON_SCALE - 1f) * clamp01(progress)

    /** 压暗叠加层透明度：brightness 0.92 → 叠加 8% 黑。 */
    fun pressDimAlpha(progress: Float, reduced: Boolean): Float =
        if (reduced) 0f else (1f - BRIGHTNESS) * clamp01(progress)

    /**
     * Dock 图标 scale：进度 0 对应新选中动作的起点 0.90，进度 1 为常态 1；
     * 弹簧过冲最多到 1.01（约 0.6% 轻微回收）；旧图标通过同一进度平滑回到 1。
     */
    fun dockIconScale(progress: Float, reduced: Boolean): Float {
        if (reduced) return 1f
        val p = progress.coerceIn(0f, DOCK_ICON_OVERSHOOT_MAX)
        return DOCK_ICON_FROM + (1f - DOCK_ICON_FROM) * p
    }

    /** 颜色插值进度：clamp 0..1，不跟着弹簧过冲。 */
    fun colorProgress(progress: Float): Float = clamp01(progress)

    /** 面板退出必须短于进入。 */
    fun exitShorterThanEnter(): Boolean = SHEET_OUT_MS < SHEET_IN_MS

    /** 面板内容错峰延迟（毫秒）。 */
    fun staggerDelayMs(index: Int): Long = index.coerceAtLeast(0) * STAGGER_MS.toLong()

    /** 面板起止进度是否已经达到「内容全部可见」阈值（opacity ≥ 0.95）。 */
    fun contentVisible(alpha: Float): Boolean = abs(clamp01(alpha) - 1f) <= 0.05f
}

/** 按压/回弹进度：按下 80ms 线性到 1，松手 220ms 弹簧回 0；可打断，从当前值续接。 */
@Composable
fun rememberPressProgress(pressed: Boolean, reduced: Boolean): Float {
    val press = remember { Animatable(0f) }
    LaunchedEffect(pressed, reduced) {
        when {
            reduced -> press.snapTo(0f)
            pressed -> press.animateTo(1f, SnappyTokens.pressSpec)
            else -> press.animateTo(0f, SnappyTokens.buttonSpring)
        }
    }
    return press.value
}
