package com.todoforce.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** 本地偏好（DataStore），不做账号、不上传。 */
data class UserSettings(
    val defaultReminderOffsetMinutes: Int = 0,
    val looseImportMode: Boolean = false,
    val focusDefaultMinutes: Int = 25,
    val vibrateOnRing: Boolean = true,
    val rampVolume: Boolean = true,
    val onboardingDone: Boolean = false,
    /** G5：用户在厂商自启动页手动确认过（系统无 API 可校验，只能由用户返回后标记）。 */
    val autostartConfirmed: Boolean = false,
    /** H3：用户自己维护的「常用提前量」（分钟），首次为空，不再预设 5/15/30/60。 */
    val customOffsets: List<Int> = emptyList(),
    /** N1：可选的外部 AI（OpenAI 兼容接口），留空即只用本地 OCR。 */
    val aiBaseUrl: String = "",
    val aiApiKey: String = "",
    val aiModel: String = "",
    /** V2.2：用户自定义铃声的显示名（空 = 使用系统默认闹铃）。 */
    val customRingtoneName: String = "",
    /** V2.3：应用内「减少动效」开关（降级为约 150ms 纯淡入）。 */
    val reduceMotion: Boolean = false,
    /** V2.5 F5：vivo「后台高耗电」开关已手动确认（系统无 API 可查）。 */
    val backendHighPowerConfirmed: Boolean = false,
)

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "todoforce_settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val OFFSET = intPreferencesKey("default_offset_minutes")
        val LOOSE = booleanPreferencesKey("loose_import_mode")
        val FOCUS_MINUTES = intPreferencesKey("focus_default_minutes")
        val VIBRATE = booleanPreferencesKey("vibrate_on_ring")
        val RAMP = booleanPreferencesKey("ramp_volume")
        val ONBOARDED = booleanPreferencesKey("onboarding_done")
        val AUTOSTART_CONFIRMED = booleanPreferencesKey("autostart_confirmed")
        val CUSTOM_OFFSETS = stringPreferencesKey("custom_offsets")
        val AI_BASE_URL = stringPreferencesKey("ai_base_url")
        val AI_API_KEY = stringPreferencesKey("ai_api_key")
        val AI_MODEL = stringPreferencesKey("ai_model")
        val CUSTOM_RINGTONE_NAME = stringPreferencesKey("custom_ringtone_name")
        val REDUCE_MOTION = booleanPreferencesKey("reduce_motion")
        val BACKEND_HIGH_POWER = booleanPreferencesKey("backend_high_power_confirmed")
    }

    val settings: Flow<UserSettings> = context.settingsDataStore.data.map { prefs ->
        UserSettings(
            defaultReminderOffsetMinutes = prefs[Keys.OFFSET] ?: 0,
            looseImportMode = prefs[Keys.LOOSE] ?: false,
            focusDefaultMinutes = prefs[Keys.FOCUS_MINUTES] ?: 25,
            vibrateOnRing = prefs[Keys.VIBRATE] ?: true,
            rampVolume = prefs[Keys.RAMP] ?: true,
            onboardingDone = prefs[Keys.ONBOARDED] ?: false,
            autostartConfirmed = prefs[Keys.AUTOSTART_CONFIRMED] ?: false,
            customOffsets = decodeOffsets(prefs[Keys.CUSTOM_OFFSETS]),
            aiBaseUrl = prefs[Keys.AI_BASE_URL].orEmpty(),
            aiApiKey = prefs[Keys.AI_API_KEY].orEmpty(),
            aiModel = prefs[Keys.AI_MODEL].orEmpty(),
            customRingtoneName = prefs[Keys.CUSTOM_RINGTONE_NAME].orEmpty(),
            reduceMotion = prefs[Keys.REDUCE_MOTION] ?: false,
            backendHighPowerConfirmed = prefs[Keys.BACKEND_HIGH_POWER] ?: false,
        )
    }

    suspend fun setDefaultOffset(minutes: Int) {
        context.settingsDataStore.edit { it[Keys.OFFSET] = minutes }
    }

    suspend fun setLooseImportMode(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.LOOSE] = enabled }
    }

    suspend fun setFocusDefaultMinutes(minutes: Int) {
        context.settingsDataStore.edit { it[Keys.FOCUS_MINUTES] = minutes }
    }

    suspend fun setVibrate(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.VIBRATE] = enabled }
    }

    suspend fun setRampVolume(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.RAMP] = enabled }
    }

    suspend fun setOnboardingDone(done: Boolean) {
        context.settingsDataStore.edit { it[Keys.ONBOARDED] = done }
    }

    suspend fun setAutostartConfirmed(confirmed: Boolean) {
        context.settingsDataStore.edit { it[Keys.AUTOSTART_CONFIRMED] = confirmed }
    }

    /** H3：新增一个「常用提前量」，去重且按分钟数升序保存。 */
    suspend fun addCustomOffset(minutes: Int) {
        if (minutes !in 1..1440) return
        context.settingsDataStore.edit { prefs ->
            val next = (decodeOffsets(prefs[Keys.CUSTOM_OFFSETS]) + minutes)
                .distinct()
                .sorted()
            prefs[Keys.CUSTOM_OFFSETS] = next.joinToString(",")
        }
    }

    /** H3：删除一个「常用提前量」。 */
    suspend fun removeCustomOffset(minutes: Int) {
        context.settingsDataStore.edit { prefs ->
            val next = decodeOffsets(prefs[Keys.CUSTOM_OFFSETS]).filterNot { it == minutes }
            prefs[Keys.CUSTOM_OFFSETS] = next.joinToString(",")
        }
    }

    /** N1：保存可选的外部 AI 配置（只存本机，不上传）。 */
    suspend fun setAiConfig(baseUrl: String, apiKey: String, model: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.AI_BASE_URL] = baseUrl.trim()
            prefs[Keys.AI_API_KEY] = apiKey.trim()
            prefs[Keys.AI_MODEL] = model.trim()
        }
    }

    /** V2.2：记录自定义铃声名称（空字符串 = 恢复系统默认）。 */
    suspend fun setCustomRingtoneName(name: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.CUSTOM_RINGTONE_NAME] = name.trim()
        }
    }

    /** V2.3：应用内「减少动效」开关。 */
    suspend fun setReduceMotion(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.REDUCE_MOTION] = enabled
        }
    }

    /** V2.5 F5：vivo 后台高耗电手动确认。 */
    suspend fun setBackendHighPowerConfirmed(confirmed: Boolean) {
        context.settingsDataStore.edit { it[Keys.BACKEND_HIGH_POWER] = confirmed }
    }

    private fun decodeOffsets(raw: String?): List<Int> =        raw?.split(",")?.mapNotNull { it.trim().toIntOrNull()?.takeIf { v -> v in 1..1440 } }
            ?.distinct()
            ?.sorted()
            ?: emptyList()
}
