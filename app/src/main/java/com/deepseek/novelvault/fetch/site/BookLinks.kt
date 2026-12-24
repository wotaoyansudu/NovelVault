package com.deepseek.novelvault.fetch.site

import com.deepseek.novelvault.fetch.model.BookCandidate
import com.deepseek.novelvault.fetch.selectors.SiteSelectors
import java.net.URI

/** 仅识别官方作品页。提取数字 id 后重建地址，分享参数不会传给抓取器。 */
internal object BookLinks {
    private val link = Regex("""https?://[^\s<>"，。！？）]+""", RegexOption.IGNORE_CASE)

    fun parse(text: String): BookCandidate? {
        val raw = link.find(text)?.value ?: return null
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        if (uri.userInfo != null || uri.port != -1) return null
        val path = uri.rawPath.orEmpty().trimEnd('/')
        fun book(site: String, prefix: String, template: String, suffix: String = ""): BookCandidate? {
            if (!path.startsWith(prefix, true) || !path.endsWith(suffix, true)) return null
            val id = path.drop(prefix.length).dropLast(suffix.length)
            if (!id.matches(Regex("[0-9]{1,20}"))) return null
            return BookCandidate(site, id, template.format(id), "", null, null, null, null)
        }
        return when (uri.host?.lowercase()) {
            "www.qidian.com", "m.qidian.com", "qidian.com" ->
                book("qidian", "/book/", SiteSelectors.Qidian.DETAIL_URL_TEMPLATE)
            "www.ciweimao.com", "m.ciweimao.com", "ciweimao.com" ->
                book("ciweimao", "/book/", SiteSelectors.Ciweimao.DETAIL_URL_TEMPLATE)
            "book.sfacg.com" -> book("sfacg", "/Novel/", SiteSelectors.Sfacg.DETAIL_URL_TEMPLATE)
            "m.sfacg.com" -> book("sfacg", "/b/", SiteSelectors.Sfacg.DETAIL_URL_TEMPLATE)
            "b.faloo.com" -> book("faloo", "/", SiteSelectors.Feiloo.DETAIL_URL_TEMPLATE, ".html")
            "fanqienovel.com", "www.fanqienovel.com" ->
                book("fanqie", "/page/", SiteSelectors.Fanqie.DETAIL_URL_TEMPLATE)
            else -> null
        }
    }
}
