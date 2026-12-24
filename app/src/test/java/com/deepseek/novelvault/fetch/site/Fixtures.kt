package com.deepseek.novelvault.fetch.site

/** 读取 app/src/test/resources/fixtures 下的真实页面裁剪。 */
internal object Fixtures {
    fun read(name: String): String {
        val stream = Fixtures::class.java.getResourceAsStream("/fixtures/" + name)
            ?: error("缺少 fixture: " + name)
        return stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }
}
