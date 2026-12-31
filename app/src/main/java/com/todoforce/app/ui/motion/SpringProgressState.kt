package com.todoforce.app.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * 统一转场状态机（Animatable<Float>）：
 * - 进度语义：1 = 未展开，0 = 完全铺满（抽纸/右推）；翻转使用 0 = 起点，1 = 展开。
 * - 支持拖动跟手：拖动时直接写 override，松手时把速度作为 spring 初速度。
 * - 中途改目标：保留当前 value 与 velocity，绝不重置 x，保证可中断、不重播。
 */
@Stable
class SpringProgressState(
    initialValue: Float,
    private val scope: CoroutineScope,
) {
    private val anim = Animatable(initialValue)
    private var override by mutableStateOf<Float?>(null)
    private var job: Job? = null

    val value: Float get() = override ?: anim.value

    /** 当前动画速度（进度/秒），用于中途改目标时传递初速度。 */
    val velocity: Float
        get() = runCatching { anim.velocity }.getOrDefault(0f)

    val isRunning: Boolean get() = job?.isActive == true

    /** 立即落到某进度（拖动开始/收起完成时使用）。 */
    fun snapTo(value: Float) {
        job?.cancel()
        job = null
        override = value
        scope.launch {
            anim.snapTo(value)
            if (override == value) override = null
        }
    }

    fun dragStart() {
        job?.cancel()
        job = null
        override = anim.value
    }

    fun dragTo(value: Float) {
        override = value
    }

    fun dragEnd(
        target: Float,
        config: MotionConfig,
        kind: MotionKind,
        velocity: Float,
        onFinished: (() -> Unit)? = null,
    ) {
        animateFrom(value, target, config, kind, velocity, onFinished)
    }

    fun animateTo(
        target: Float,
        config: MotionConfig,
        kind: MotionKind,
        initialVelocity: Float = velocity,
        onFinished: (() -> Unit)? = null,
    ) {
        animateFrom(value, target, config, kind, initialVelocity, onFinished)
    }

    fun animateFrom(
        start: Float,
        target: Float,
        config: MotionConfig,
        kind: MotionKind,
        initialVelocity: Float = 0f,
        onFinished: (() -> Unit)? = null,
    ) {
        job?.cancel()
        override = start
        val animationSpec = config.animationSpecFor(kind)
        job = scope.launch {
            anim.snapTo(start)
            if (override == start) override = null
            anim.animateTo(
                targetValue = target,
                animationSpec = animationSpec,
                initialVelocity = initialVelocity,
            )
            onFinished?.invoke()
        }
    }

    /** 取消当前动画（不改变当前进度，供外部状态切换使用）。 */
    fun cancel() {
        job?.cancel()
        job = null
    }
}
