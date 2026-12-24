package com.deepseek.novelvault.fetch.site

/** 只在本进程内短暂复用成功结果，失败和取消不写入缓存。 */
internal class RecentResults<K, V : Any>(private val limit: Int, seconds: Long) {
    private val ttl = seconds * 1_000_000_000L
    private val entries = LinkedHashMap<K, Pair<Long, V>>(limit, 0.75f, true)

    @Synchronized
    operator fun get(key: K): V? {
        val (time, value) = entries[key] ?: return null
        if (System.nanoTime() - time < ttl) return value
        entries.remove(key)
        return null
    }

    @Synchronized
    operator fun set(key: K, value: V) {
        entries[key] = System.nanoTime() to value
        if (entries.size > limit) entries.remove(entries.keys.first())
    }
}
