package com.deepseek.novelvault.data.sync

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * 同步层最小键值接口（与 ui/settings 的 SettingsStorage 同一套路）。
 *
 * 单测用内存实现，既能验证「落盘的只有密文」，也不需要 Robolectric。
 */
interface SyncKeyValueStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
    fun getLong(key: String, defaultValue: Long): Long
    fun putLong(key: String, value: Long)
    fun getBoolean(key: String, defaultValue: Boolean): Boolean
    fun putBoolean(key: String, value: Boolean)
    fun remove(key: String)

    /** 现有键名快照：用于「lastSync 是否写过」与「只存密文」的断言。 */
    fun keys(): Set<String>
}

/** SharedPreferences 适配（文件名 sync_prefs）。 */
class SharedPreferencesSyncStore(
    private val preferences: SharedPreferences,
) : SyncKeyValueStore {

    override fun getString(key: String): String? = preferences.getString(key, null)

    override fun putString(key: String, value: String) {
        preferences.edit { putString(key, value) }
    }

    override fun getLong(key: String, defaultValue: Long): Long =
        preferences.getLong(key, defaultValue)

    override fun putLong(key: String, value: Long) {
        preferences.edit { putLong(key, value) }
    }

    override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
        preferences.getBoolean(key, defaultValue)

    override fun putBoolean(key: String, value: Boolean) {
        preferences.edit { putBoolean(key, value) }
    }

    override fun remove(key: String) {
        preferences.edit { remove(key) }
    }

    override fun keys(): Set<String> = preferences.all.keys.toSet()

    companion object {
        const val FILE_NAME: String = "sync_prefs"

        fun create(context: Context): SharedPreferencesSyncStore = SharedPreferencesSyncStore(
            context.applicationContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE),
        )
    }
}
