package com.todoforce.app.ui.motion

import androidx.compose.animation.core.FloatSpringSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** V2.3 动效规格、降级判定、松手阈值与进度状态机单测。 */
class MotionSpecTest {

    @Test
    fun standardSpringsMatchMotionSpec() {
        val config = MotionConfig(reduced = false)
        assertEquals(1.0f, config.sheetSpring.dampingRatio)
        assertEquals(560f, config.sheetSpring.stiffness)
        assertEquals(1.0f, config.pushSpring.dampingRatio)
        assertEquals(650f, config.pushSpring.stiffness)
        assertEquals(0.8f, config.flipSpring.dampingRatio)
        assertEquals(320f, config.flipSpring.stiffness)

        val sheetSpec = config.animationSpecFor(MotionKind.SHEET)
        assertEquals(1.0f, sheetSpec.dampingRatio)
        assertEquals(560f, sheetSpec.stiffness)
        val pushSpec = config.animationSpecFor(MotionKind.PUSH)
        assertEquals(1.0f, pushSpec.dampingRatio)
        assertEquals(650f, pushSpec.stiffness)
        val flipSpec = config.animationSpecFor(MotionKind.FLIP)
        assertEquals(0.8f, flipSpec.dampingRatio)
        assertEquals(320f, flipSpec.stiffness)
    }

    @Test
    fun reducedConfigUsesSingleFadeSpringForAllKinds() {
        val config = MotionConfig(reduced = true)
        assertEquals(1.0f, config.reducedSpring.dampingRatio)
        assertEquals(4200f, config.reducedSpring.stiffness)
        for (kind in MotionKind.entries) {
            assertEquals(config.reducedSpring, config.springFor(kind))
        }
    }

    @Test
    fun reducePolicyIgnoresPowerSaveAndKeepsOtherTriggers() {
        assertFalse(MotionPolicy.shouldReduce(appReduced = false, powerSave = false, lowRam = false, animatorScale = 1f))
        assertTrue(MotionPolicy.shouldReduce(appReduced = true, powerSave = false, lowRam = false, animatorScale = 1f))
        // V2.6：省电 / 超级省电模式保留完整动效，不再触发降级
        assertFalse(MotionPolicy.shouldReduce(appReduced = false, powerSave = true, lowRam = false, animatorScale = 1f))
        assertTrue(MotionPolicy.shouldReduce(appReduced = false, powerSave = false, lowRam = true, animatorScale = 1f))
        assertTrue(MotionPolicy.shouldReduce(appReduced = false, powerSave = false, lowRam = false, animatorScale = 0f))
    }

    @Test
    fun dismissThresholdsMatchSpec() {
        assertFalse(MotionThresholds.dismissSheet(progress = 0.26f, velocity = 0f))
        assertTrue(MotionThresholds.dismissSheet(progress = 0.27f, velocity = 0f))
        assertTrue(MotionThresholds.dismissSheet(progress = 0.10f, velocity = 0.36f))
        assertFalse(MotionThresholds.dismissPush(progress = 0.34f, velocity = 0f))
        assertTrue(MotionThresholds.dismissPush(progress = 0.35f, velocity = 0f))
        assertTrue(MotionThresholds.dismissPush(progress = 0.10f, velocity = 0.36f))
    }

    @Test
    fun springSettleDurationsFallInAcceptanceRange() {
        val config = MotionConfig(reduced = false)
        val sheetMs = composeDurationMs(config.sheetSpring)
        val pushMs = composeDurationMs(config.pushSpring)
        val flipMs = composeDurationMs(config.flipSpring)
        val reducedMs = composeDurationMs(config.reducedSpring)
        assertTrue("sheet=$sheetMs", sheetMs in 300f..420f)
        assertTrue("push=$pushMs", pushMs in 300f..420f)
        assertTrue("flip=$flipMs", flipMs in 300f..420f)
        assertTrue("reduced=$reducedMs", reducedMs in 120f..200f)
    }

    private fun composeDurationMs(spec: MotionSpring): Float {
        val springSpec = FloatSpringSpec(
            dampingRatio = spec.dampingRatio,
            stiffness = spec.stiffness,
            visibilityThreshold = spec.visibilityThreshold,
        )
        return springSpec.getDurationNanos(1f, 0f, 0f) / 1_000_000f
    }

    @Test
    fun progressStateDragOverrideAndSnapWork() = runBlocking {
        val state = SpringProgressState(1f, CoroutineScope(Dispatchers.Unconfined))
        state.dragStart()
        state.dragTo(0.42f)
        assertEquals(0.42f, state.value, 0.0001f)
        state.cancel()
        state.snapTo(0.25f)
        yield()
        assertEquals(0.25f, state.value, 0.0001f)
    }
}
