package com.todoforce.app.domain.alarm

import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager

/**
 * F8：响铃输出路由。
 *
 * 外放时用 USAGE_ALARM + STREAM_ALARM（闹钟音量、可穿透免打扰）；
 * 插着耳机（有线 / USB / 蓝牙）时切到 USAGE_MEDIA + STREAM_MUSIC，
 * 否则部分机型会把声音强行打在外放上，用户戴耳机却听不到。
 */
object RingRoute {

    private val HEADPHONE_TYPES = setOf(
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
    )

    fun hasHeadphones(outputDeviceTypes: Collection<Int>): Boolean =
        outputDeviceTypes.any { it in HEADPHONE_TYPES }

    /**
     * V2.3：找到当前生效的耳机输出设备。
     * 部分机型（如 vivo 开启「双路音频」或蓝牙+外放同时输出）即使切到 USAGE_MEDIA，
     * 仍会同时从外放出声；用 MediaPlayer.setPreferredDevice 显式锁定耳机单路输出。
     */
    fun headphoneDevice(audioManager: AudioManager): AudioDeviceInfo? =
        runCatching {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                .firstOrNull { it.type in HEADPHONE_TYPES && it.isSink }
        }.getOrNull()

    fun headphonesConnected(audioManager: AudioManager): Boolean =
        runCatching {
            hasHeadphones(audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.type })
        }.getOrDefault(false)

    fun usage(headphones: Boolean): Int =
        if (headphones) AudioAttributes.USAGE_MEDIA else AudioAttributes.USAGE_ALARM

    fun stream(headphones: Boolean): Int =
        if (headphones) AudioManager.STREAM_MUSIC else AudioManager.STREAM_ALARM

    fun attributes(headphones: Boolean): AudioAttributes =
        AudioAttributes.Builder()
            .setUsage(usage(headphones))
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
}
