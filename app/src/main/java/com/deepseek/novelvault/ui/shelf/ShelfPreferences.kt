package com.deepseek.novelvault.ui.shelf

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.deepseek.novelvault.data.repo.NovelSortKey

/**
 * 排序选择的持久化接口（docs/01 FR-BROWSE-05「选择持久化」）。
 *
 * 只存一个枚举值，所以没有引入 DataStore：离线 Gradle 缓存里也没有 androidx.datastore 工件。
 * 后续若接入 DataStore，只需新增一个 [ShelfSortStore] 实现并在 [ShelfSortStores] 里替换，
 * ViewModel 与页面不需要改动（技术债已报队长转 doc-sync）。
 */
interface ShelfSortStore {
    fun read(): NovelSortKey

    fun save(sort: NovelSortKey)
}

/**
 * 最小键值接口：把「存哪里」与「怎么编解码」分开。
 *
 * 这样单测可以在 JVM 上用内存实现覆盖默认值与读写，不需要 Robolectric 或真实 SharedPreferences。
 */
interface ShelfKeyValueStore {
    fun getString(key: String): String?

    fun putString(key: String, value: String)
}

/** 存储格式编解码：只认枚举名，坏数据/旧版本数据回落到默认值。 */
object ShelfSortCodec {

    const val KEY_SORT: String = "shelf_sort"

    val default: NovelSortKey = NovelSortKey.CREATED_DESC

    fun encode(sort: NovelSortKey): String = sort.name

    fun decode(name: String?): NovelSortKey =
        NovelSortKey.entries.firstOrNull { it.name == name } ?: default
}

/** 组合了编解码的默认实现；真正落盘由 [ShelfKeyValueStore] 负责。 */
class DefaultShelfSortStore(
    private val store: ShelfKeyValueStore,
) : ShelfSortStore {

    override fun read(): NovelSortKey = ShelfSortCodec.decode(store.getString(ShelfSortCodec.KEY_SORT))

    override fun save(sort: NovelSortKey) {
        store.putString(ShelfSortCodec.KEY_SORT, ShelfSortCodec.encode(sort))
    }
}

/** SharedPreferences 适配（文件名 shelf_prefs）。 */
class SharedPreferencesKeyValueStore(
    private val preferences: SharedPreferences,
) : ShelfKeyValueStore {

    override fun getString(key: String): String? = preferences.getString(key, null)

    override fun putString(key: String, value: String) {
        preferences.edit { putString(key, value) }
    }
}

object ShelfSortStores {

    const val FILE_NAME: String = "shelf_prefs"

    fun create(context: Context): ShelfSortStore = DefaultShelfSortStore(
        SharedPreferencesKeyValueStore(
            context.applicationContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE),
        ),
    )
}

/**
 * 首启引导的持久化标记（docs/03 §3 首启引导：双条件之一「从未写入过任何书」）。
 *
 * 语义是「曾经有过数据」而不是「当前有数据」：一旦置真就永久保留，
 * 用户把书全删光之后只回到普通空态，不会再看到首启引导。
 */
interface ShelfFirstLaunchStore {

    fun hasEverHadData(): Boolean

    fun markHasEverHadData()
}

/** 存储键：只认 "1"，缺失/坏数据都按「从未有过数据」处理（首启引导宁可在空库时多显示一次）。 */
object ShelfFirstLaunchCodec {

    const val KEY_HAS_EVER_HAD_DATA: String = "shelf_has_ever_had_data"

    const val VALUE_TRUE: String = "1"
}

/** 组合了编解码的默认实现；落盘同样交给 [ShelfKeyValueStore]（与排序共用 shelf_prefs）。 */
class DefaultShelfFirstLaunchStore(
    private val store: ShelfKeyValueStore,
) : ShelfFirstLaunchStore {

    override fun hasEverHadData(): Boolean =
        store.getString(ShelfFirstLaunchCodec.KEY_HAS_EVER_HAD_DATA) == ShelfFirstLaunchCodec.VALUE_TRUE

    override fun markHasEverHadData() {
        store.putString(
            ShelfFirstLaunchCodec.KEY_HAS_EVER_HAD_DATA,
            ShelfFirstLaunchCodec.VALUE_TRUE,
        )
    }
}

object ShelfFirstLaunchStores {

    fun create(context: Context): ShelfFirstLaunchStore = DefaultShelfFirstLaunchStore(
        SharedPreferencesKeyValueStore(
            context.applicationContext.getSharedPreferences(
                ShelfSortStores.FILE_NAME,
                Context.MODE_PRIVATE,
            ),
        ),
    )
}
