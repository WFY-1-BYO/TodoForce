package com.todoforce.app.alarm

import android.content.Intent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * V2.5 F4：开机/系统事件入口的边界。
 * - BootReceiver 处理开机、改时间、改时区、覆盖安装、快启。
 * - Android 8+ 下省电模式/解锁广播不能靠 manifest 静态注册，必须走进程内动态监听（F4a）。
 */
class BootActionTest {

    @Test
    fun `boot receiver handles boot and clock changes`() {
        val actions = BootReceiver.HANDLED_ACTIONS
        assertTrue(Intent.ACTION_BOOT_COMPLETED in actions)
        assertTrue(Intent.ACTION_TIME_CHANGED in actions)
        assertTrue(Intent.ACTION_TIMEZONE_CHANGED in actions)
        assertTrue(Intent.ACTION_MY_PACKAGE_REPLACED in actions)
        assertTrue("android.intent.action.QUICKBOOT_POWERON" in actions)
    }

    @Test
    fun `implicit power save and user present are not statically registered`() {
        val actions = BootReceiver.HANDLED_ACTIONS
        assertFalse(android.os.PowerManager.ACTION_POWER_SAVE_MODE_CHANGED in actions)
        assertFalse(Intent.ACTION_USER_PRESENT in actions)
    }

    @Test
    fun `reconcile job period respects work manager minimum interval`() {
        assertTrue(ReconcileJobService.PERIOD_MS >= 15 * 60 * 1000L)
    }
}
