package com.todoforce.app.ui.motion

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** V2.5 B6/B7：降级原因集合、阈值边界与进度状态机中途改目标不重置。 */
class MotionPolicyTest {

    @Test
    fun `no condition returns standard without reasons`() {
        val decision = MotionPolicy.decide(appReduced = false, powerSave = false, lowRam = false, animatorScale = 1f)
        assertFalse(decision.reduced)
        assertTrue(decision.reasons.isEmpty())
        assertEquals("标准", decision.summary())
    }

    @Test
    fun `each condition alone reports its own reason`() {
        assertEquals(
            setOf(MotionReason.APP_TOGGLE),
            MotionPolicy.decide(true, false, false, 1f).reasons,
        )
        // V2.6：省电 / 超级省电模式不再降级，也不再产生降级原因
        val powerSaveDecision = MotionPolicy.decide(false, true, false, 1f)
        assertFalse(powerSaveDecision.reduced)
        assertTrue(powerSaveDecision.reasons.isEmpty())
        assertEquals("标准", powerSaveDecision.summary())
        assertEquals(
            setOf(MotionReason.LOW_RAM),
            MotionPolicy.decide(false, false, true, 1f).reasons,
        )
        assertEquals(
            setOf(MotionReason.ANIMATOR_SCALE_ZERO),
            MotionPolicy.decide(false, false, false, 0f).reasons,
        )
    }

    @Test
    fun `multiple conditions keep all reasons in stable order`() {
        val decision = MotionPolicy.decide(appReduced = true, powerSave = true, lowRam = false, animatorScale = 0f)
        assertTrue(decision.reduced)
        assertEquals(
            setOf(MotionReason.APP_TOGGLE, MotionReason.ANIMATOR_SCALE_ZERO),
            decision.reasons,
        )
        assertEquals("降级（原因：应用内「减少动效」开关、系统动画缩放为 0）", decision.summary())
    }

    @Test
    fun `animator scale of one is not reduced and small non-zero is not zero`() {
        assertFalse(MotionPolicy.decide(false, false, false, 1f).reduced)
        assertFalse(MotionPolicy.decide(false, false, false, 0.5f).reduced)
        assertTrue(MotionPolicy.decide(false, false, false, 0f).reduced)
    }

    @Test
    fun `dismiss threshold boundaries are strict greater than`() {
        // 正好 0.26 / 0.35 不触发松手，略大于才触发
        assertFalse(MotionThresholds.dismissSheet(0.26f, 0f))
        assertTrue(MotionThresholds.dismissSheet(0.2601f, 0f))
        assertFalse(MotionThresholds.dismissSheet(0f, 0.35f))
        assertTrue(MotionThresholds.dismissSheet(0f, 0.3501f))
    }

    @Test
    fun `mid-flight retarget keeps current progress instead of resetting`() = runBlocking {
        val state = SpringProgressState(1f, CoroutineScope(Dispatchers.Unconfined))
        val config = MotionConfig(reduced = false)
        state.animateFrom(1f, 0f, config, MotionKind.SHEET, 0f)
        yield()
        state.dragStart()
        state.dragTo(0.42f)
        state.dragEnd(0f, config, MotionKind.SHEET, 0.8f)
        // 中途改目标后进度从当前值继续，不回弹到起点
        assertEquals(0.42f, state.value, 0.001f)
        // velocity 可读取且不因改目标抛异常（保留初速度传给 spring）
        assertTrue(state.velocity.isFinite())
        state.cancel()
        yield()
    }
}
