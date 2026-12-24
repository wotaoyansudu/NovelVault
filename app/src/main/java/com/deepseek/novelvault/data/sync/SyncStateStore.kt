package com.deepseek.novelvault.data.sync

/**
 * 上次同步的结果（设置页直接读：时间 / 成败 / 文件大小 / 可读提示）。
 *
 * 记录写在 SharedPreferences，App 重启后仍可展示「上次同步：2026-11-25 21:10 成功 12.4 KB」。
 */
data class SyncState(
    val lastSyncAtMillis: Long,
    val success: Boolean,
    val sizeBytes: Int,
    val message: String,
)

interface SyncStateStore {
    fun read(): SyncState?
    fun write(state: SyncState)
    fun clear()
}

class PreferencesSyncStateStore(
    private val storage: SyncKeyValueStore,
) : SyncStateStore {

    override fun read(): SyncState? {
        if (!storage.keys().contains(KEY_AT)) return null
        return SyncState(
            lastSyncAtMillis = storage.getLong(KEY_AT, 0L),
            success = storage.getBoolean(KEY_SUCCESS, false),
            sizeBytes = storage.getLong(KEY_SIZE, 0L).toInt(),
            message = storage.getString(KEY_MESSAGE).orEmpty(),
        )
    }

    override fun write(state: SyncState) {
        storage.putLong(KEY_AT, state.lastSyncAtMillis)
        storage.putBoolean(KEY_SUCCESS, state.success)
        storage.putLong(KEY_SIZE, state.sizeBytes.toLong())
        storage.putString(KEY_MESSAGE, state.message)
    }

    override fun clear() {
        storage.remove(KEY_AT)
        storage.remove(KEY_SUCCESS)
        storage.remove(KEY_SIZE)
        storage.remove(KEY_MESSAGE)
    }

    companion object {
        const val KEY_AT: String = "sync_last_at"
        const val KEY_SUCCESS: String = "sync_last_success"
        const val KEY_SIZE: String = "sync_last_size"
        const val KEY_MESSAGE: String = "sync_last_message"
    }
}
