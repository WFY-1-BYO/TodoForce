package com.todoforce.app.ui.motion

import androidx.compose.animation.core.FloatSpringSpec
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** V2.6 iOS Snappy：token、弹簧停稳时长、过冲上限、按下/Dock 映射与错峰规则。 */
class SnappyMotionTest {

    private fun durationMs(dampingRatio: Float, stiffness: Float, threshold: Float): Float =
        FloatSpringSpec(
            dampingRatio = dampingRatio,
            stiffness = stiffness,
            visibilityThreshold = threshold,
        ).getDurationNanos(initialValue = 1f, targetValue = 0f, initialVelocity = 0f) / 1_000_000f

    private fun overshoot(zeta: Float): Float =
        exp((-PI * zeta / sqrt(1f - zeta * zeta)).toDouble()).toFloat()

    @Test
    fun `spring durations match Snappy tiers`() {
        val dock = durationMs(SnappyTokens.DOCK_ZETA, SnappyTokens.DOCK_STIFFNESS, SnappyTokens.DOCK_THRESHOLD)
        val button = durationMs(SnappyTokens.BUTTON_ZETA, SnappyTokens.BUTTON_STIFFNESS, SnappyTokens.BUTTON_THRESHOLD)
        val sheetIn = durationMs(SnappyTokens.SHEET_IN_ZETA, SnappyTokens.SHEET_IN_STIFFNESS, SnappyTokens.SHEET_IN_THRESHOLD)
        val sheetOut = durationMs(SnappyTokens.SHEET_OUT_ZETA, SnappyTokens.SHEET_OUT_STIFFNESS, SnappyTokens.SHEET_OUT_THRESHOLD)
        val all = "dock=$dock button=$button sheetIn=$sheetIn sheetOut=$sheetOut"
        assertTrue(all, dock in 310f..370f && button in 190f..250f && sheetIn in 470f..530f && sheetOut in 250f..310f)
        assertTrue(SnappyTokens.exitShorterThanEnter())
    }

    @Test
    fun `physical constants follow stiffness and damping formula`() {
        fun checkT(stiffness: Float, zeta: Float, durationMs: Int) {
            val omega = 6.5f / (durationMs / 1000f)
            assertEquals(omega * omega, stiffness, stiffness * 0.02f)
            val damping = 2f * zeta * omega
            assertEquals(damping, 2f * zeta * sqrt(stiffness), damping * 0.03f)
        }
        checkT(SnappyTokens.DOCK_STIFFNESS, SnappyTokens.DOCK_ZETA, SnappyTokens.DOCK_MS)
        checkT(SnappyTokens.BUTTON_STIFFNESS, SnappyTokens.BUTTON_ZETA, SnappyTokens.BUTTON_MS)
        checkT(SnappyTokens.SHEET_IN_STIFFNESS, SnappyTokens.SHEET_IN_ZETA, SnappyTokens.SHEET_IN_MS)
        checkT(SnappyTokens.SHEET_OUT_STIFFNESS, SnappyTokens.SHEET_OUT_ZETA, SnappyTokens.SHEET_OUT_MS)
    }

    @Test
    fun `overshoot stays within one percent for all three zeta values`() {
        assertTrue(overshoot(SnappyTokens.DOCK_ZETA) <= 0.01f)
        assertTrue(overshoot(SnappyTokens.BUTTON_ZETA) <= 0.01f)
        assertTrue(overshoot(SnappyTokens.SHEET_IN_ZETA) <= 0.01f)
        assertTrue(overshoot(SnappyTokens.SHEET_OUT_ZETA) <= 0.0025f)
        assertTrue(overshoot(SnappyTokens.DOCK_ZETA) > 0.005f)
    }

    @Test
    fun `press scale rotation icon and dim share one progress`() {
        assertEquals(1f, SnappyTokens.pressButtonScale(0f, false), 0.0001f)
        assertEquals(0f, SnappyTokens.pressIconRotation(0f, false), 0.0001f)
        assertEquals(1f, SnappyTokens.pressIconScale(0f, false), 0.0001f)
        assertEquals(0f, SnappyTokens.pressDimAlpha(0f, false), 0.0001f)

        assertEquals(0.93f, SnappyTokens.pressButtonScale(1f, false), 0.0001f)
        assertEquals(90f, SnappyTokens.pressIconRotation(1f, false), 0.0001f)
        assertEquals(1.14f, SnappyTokens.pressIconScale(1f, false), 0.0001f)
        assertEquals(0.08f, SnappyTokens.pressDimAlpha(1f, false), 0.0001f)

        // 进度越界 / 过冲一律 clamp
        assertEquals(0.93f, SnappyTokens.pressButtonScale(1.4f, false), 0.0001f)
        assertEquals(90f, SnappyTokens.pressIconRotation(-0.5f, false) + 90f, 0.0001f)
        assertEquals(SnappyTokens.PRESS_MS, 80)
        // reduced-motion：不做缩放 / 旋转 / 压暗
        assertEquals(1f, SnappyTokens.pressButtonScale(1f, true), 0.0001f)
        assertEquals(0f, SnappyTokens.pressIconRotation(1f, true), 0.0001f)
        assertEquals(1f, SnappyTokens.pressIconScale(1f, true), 0.0001f)
        assertEquals(0f, SnappyTokens.pressDimAlpha(1f, true), 0.0001f)
    }

    @Test
    fun `dock icon scale starts at 0_90 and overshoot stays under 1_01`() {
        assertEquals(1f, SnappyTokens.dockIconScale(1f, false), 0.0001f)
        assertEquals(0.90f, SnappyTokens.dockIconScale(0f, false), 0.0001f)
        assertEquals(0.95f, SnappyTokens.dockIconScale(0.5f, false), 0.0001f)
        val peak = SnappyTokens.dockIconScale(1f + overshoot(0.85f), false)
        assertTrue("peak=$peak", peak <= 1.01f)
        // 过冲上限 cap 到 1.01
        assertEquals(1.001f, SnappyTokens.dockIconScale(2f, false), 0.0001f)
        // 旧图标从当前进度平滑回到 1（同一映射函数）
        assertEquals(1f, SnappyTokens.dockIconScale(1f, false), 0.0001f)
        // reduced
        assertEquals(1f, SnappyTokens.dockIconScale(0.3f, true), 0.0001f)
    }

    @Test
    fun `color interpolation clamps to zero one`() {
        assertEquals(0f, SnappyTokens.colorProgress(-0.2f), 0.0001f)
        assertEquals(1f, SnappyTokens.colorProgress(1.2f), 0.0001f)
        assertEquals(0.5f, SnappyTokens.colorProgress(0.5f), 0.0001f)
    }

    @Test
    fun `stagger is sixty ms per block and content visible before sheet settles`() {
        assertEquals(0L, SnappyTokens.staggerDelayMs(0))
        assertEquals(60L, SnappyTokens.staggerDelayMs(1))
        assertEquals(120L, SnappyTokens.staggerDelayMs(2))
        assertEquals(180L, SnappyTokens.staggerDelayMs(3))
        assertEquals(240L, SnappyTokens.staggerDelayMs(4))
        assertTrue(SnappyTokens.contentVisible(0.96f))
        assertFalse(SnappyTokens.contentVisible(0.90f))
        // 124px 错峰偏移对应 12dp 常量
        assertEquals(12, SnappyTokens.STAGGER_OFFSET_DP)
        assertTrue(SnappyTokens.STAGGER_STIFFNESS > 0f)
        assertTrue(abs(1f - 1f) < 0.001f)
    }
}
