package com.deepseek.novelvault.ui.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** 字号档位，比例严格按 docs/03 §1.2：0.9 / 1.0 / 1.15。 */
enum class FontScale(val scale: Float) {
    SMALL(0.9f),
    STANDARD(1.0f),
    LARGE(1.15f),
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val fontScale: FontScale = FontScale.STANDARD,
    val dynamicColor: Boolean = true,
)

/**
 * 设置持久化接口（docs/01 FR-SET-01/02）。
 *
 * 目前用 SharedPreferences；与 ui/shelf 的 ShelfSortStore 同一套路：接口 + 键值存储 + 编解码，
 * 后续换 DataStore 只需新增实现，页面与 ViewModel 不改。
 *
 * `settings` 是进程内实时状态，MainActivity 收集它来即时切换主题/字号/动态取色。
 */
interface SettingsStore {
    val settings: StateFlow<AppSettings>

    fun setThemeMode(mode: ThemeMode)
    fun setFontScale(scale: FontScale)
    fun setDynamicColor(enabled: Boolean)
}

/** 最小键值接口：便于 JVM 单测用内存实现覆盖默认值、读写与非法值回落。 */
interface SettingsStorage {
    fun getString(key: String): String?
    fun getBoolean(key: String, defaultValue: Boolean): Boolean
    fun putString(key: String, value: String)
    fun putBoolean(key: String, value: Boolean)
}

/** SharedPreferences 适配（文件名 settings_prefs）。 */
class SharedPreferencesStorage(
    private val preferences: SharedPreferences,
) : SettingsStorage {
    override fun getString(key: String): String? = preferences.getString(key, null)

    override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
        preferences.getBoolean(key, defaultValue)

    override fun putString(key: String, value: String) {
        preferences.edit { putString(key, value) }
    }

    override fun putBoolean(key: String, value: Boolean) {
        preferences.edit { putBoolean(key, value) }
    }
}

/** 编解码：只认枚举名；坏数据/旧版本数据回落到默认值。 */
object SettingsCodec {
    const val KEY_THEME: String = "settings_theme"
    const val KEY_FONT_SCALE: String = "settings_font_scale"
    const val KEY_DYNAMIC_COLOR: String = "settings_dynamic_color"

    val default: AppSettings = AppSettings()

    fun decodeTheme(raw: String?): ThemeMode =
        ThemeMode.entries.firstOrNull { it.name == raw } ?: default.themeMode

    fun decodeFontScale(raw: String?): FontScale =
        FontScale.entries.firstOrNull { it.name == raw } ?: default.fontScale

    fun encodeTheme(mode: ThemeMode): String = mode.name

    fun encodeFontScale(scale: FontScale): String = scale.name
}

/** SharedPreferences 实现（真正的落盘由 [SettingsStorage] 负责）。 */
class SharedPreferencesSettingsStore(
    private val storage: SettingsStorage,
) : SettingsStore {

    private val state = MutableStateFlow(readFromStorage())

    override val settings: StateFlow<AppSettings> = state.asStateFlow()

    override fun setThemeMode(mode: ThemeMode) {
        storage.putString(SettingsCodec.KEY_THEME, SettingsCodec.encodeTheme(mode))
        state.value = state.value.copy(themeMode = mode)
    }

    override fun setFontScale(scale: FontScale) {
        storage.putString(SettingsCodec.KEY_FONT_SCALE, SettingsCodec.encodeFontScale(scale))
        state.value = state.value.copy(fontScale = scale)
    }

    override fun setDynamicColor(enabled: Boolean) {
        storage.putBoolean(SettingsCodec.KEY_DYNAMIC_COLOR, enabled)
        state.value = state.value.copy(dynamicColor = enabled)
    }

    private fun readFromStorage(): AppSettings = AppSettings(
        themeMode = SettingsCodec.decodeTheme(storage.getString(SettingsCodec.KEY_THEME)),
        fontScale = SettingsCodec.decodeFontScale(storage.getString(SettingsCodec.KEY_FONT_SCALE)),
        dynamicColor = storage.getBoolean(SettingsCodec.KEY_DYNAMIC_COLOR, SettingsCodec.default.dynamicColor),
    )

    companion object {
        const val FILE_NAME: String = "settings_prefs"

        fun create(context: Context): SharedPreferencesSettingsStore = SharedPreferencesSettingsStore(
            SharedPreferencesStorage(
                context.applicationContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE),
            ),
        )
    }
}
