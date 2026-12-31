package com.todoforce.app.ui.motion

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlin.math.abs

/** 垂直拖动跟手（抽纸上推下拉收回）：松手回调 px/s 速度。 */
fun Modifier.verticalDragProgress(
    enabled: Boolean,
    onDragStart: () -> Unit,
    onDrag: (dy: Float) -> Unit,
    onDragEnd: (velocityY: Float) -> Unit,
): Modifier = if (!enabled) {
    this
} else {
    pointerInput(enabled) {
        val tracker = VelocityTracker()
        detectVerticalDragGestures(
            onDragStart = {
                tracker.resetTracking()
                onDragStart()
            },
            onVerticalDrag = { change, dragAmount ->
                tracker.addPosition(change.uptimeMillis, change.position)
                onDrag(dragAmount)
            },
            onDragEnd = { onDragEnd(tracker.calculateVelocity().y) },
            onDragCancel = { onDragEnd(0f) },
        )
    }
}

/**
 * 左缘 26dp 热区右滑返回（导入页）：
 * 只有手指从屏幕左缘开始时才拦截，不影响页面内点击；松手回调 px/s 速度。
 */
fun Modifier.edgeSwipeBack(
    enabled: Boolean,
    edgeWidthPx: Float,
    onDragStart: () -> Unit,
    onDrag: (dx: Float) -> Unit,
    onDragEnd: (velocityX: Float) -> Unit,
): Modifier = if (!enabled) {
    this
} else {
    pointerInput(enabled, edgeWidthPx) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (down.position.x > edgeWidthPx) return@awaitEachGesture
            val tracker = VelocityTracker()
            tracker.addPosition(down.uptimeMillis, down.position)
            var started = false
            val completed = drag(down.id) { change ->
                val totalDx = change.position.x - down.position.x
                if (!started && abs(totalDx) > viewConfiguration.touchSlop) {
                    started = true
                    onDragStart()
                }
                if (started) {
                    tracker.addPosition(change.uptimeMillis, change.position)
                    onDrag(change.positionChange().x)
                    change.consume()
                }
            }
            if (started) {
                val velocity = if (completed) tracker.calculateVelocity().x else 0f
                onDragEnd(velocity)
            }
        }
    }
}
