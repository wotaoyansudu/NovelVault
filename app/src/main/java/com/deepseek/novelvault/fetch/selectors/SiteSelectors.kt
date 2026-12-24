package com.deepseek.novelvault.fetch.selectors

/**
 * 站点入口 URL、请求 UA 与全部 DOM 选择器的唯一集中处（docs/02 §3.4）。
 *
 * **这是唯一允许硬编码站点结构的地方**：站点改版时只改本文件，适配器与解析器不得再出现 CSS。
 * 抓取范围仅限搜索页与详情页的公开元数据；任何章节/正文 URL 都不在此出现（docs/02 §3.3）。
 */
object SiteSelectors {
    object Sfacg {
        const val SITE_KEY = "sfacg"
        const val SEARCH_URL_TEMPLATE = "https://s.sfacg.com/?Key=%s&S=1&SS=0"
        const val DETAIL_URL_TEMPLATE = "https://book.sfacg.com/Novel/%s/"
        const val LINK = "a[id*=_ResultList_LinkInfo_]"
        const val CARD = "ul"
        const val IMAGE = "img[id*=_ResultList_Cover_]"
        const val TITLE = "h1.title > span.text"
        const val AUTHOR = ".author-name span"
        const val STATS = ".text-row span.text:contains(字数)"
        const val INTRO = "p.introduce"
        const val COVER = ".figure img[src*=NovelCover]"
    }


    /** 与 sources.site_key 严格一致的站点键（见 SourceSeed.FETCHABLE_SITE_KEYS）。 */
    object Fanqie {
        const val SITE_KEY = "fanqie"
        const val SEARCH_URL_TEMPLATE = "https://fanqienovel.com/search/%s"
        const val DETAIL_URL_TEMPLATE = "https://fanqienovel.com/page/%s"

        const val SEARCH_BOOK_LINK = "a[href*='/page/']"
        const val SEARCH_EMPTY_MARKER = "没有搜索到相关结果"
        const val SEARCH_EMPTY_MARKER_ALT = "共 0 项相关的结果"
        const val SEARCH_COVER_IMAGE = "img"

        const val DETAIL_TITLE = "h1.info-name, .info-name > h1"
        const val DETAIL_AUTHOR = ".info-author, .author-info .author-name-text"
        const val DETAIL_WORD_COUNT = ".info-count-word"
        const val DETAIL_STATUS = ".info-label-yellow"
        const val DETAIL_INTRO = ".abstract-content-text, .page-abstract-content"
        const val DETAIL_COVER = "img.page-header-img, .page-header-info img.book-cover-img"
        const val DETAIL_ID_REGEX = "/page/(\\d+)"
    }

    object Qidian {
        const val SITE_KEY = "qidian"
        const val SEARCH_URL_TEMPLATE = "https://www.qidian.com/so/%s.html"
        const val DETAIL_URL_TEMPLATE = "https://www.qidian.com/book/%s/"
        /** 移动站兜底：www 在移动 UA 下通常 302 到这里；202 探针未放行时直接打开移动站。 */
        const val DETAIL_MOBILE_URL_TEMPLATE = "https://m.qidian.com/book/%s/"

        const val SEARCH_CARD = "a[data-bid]"
        const val SEARCH_TITLE = "h2"
        const val SEARCH_AUTHOR = "p[class*=searchBookAuthor]"
        const val SEARCH_DESCRIPTION = "p[class*=searchBookDesc]"
        const val SEARCH_TAGS = "div[class*=tags] p"
        const val SEARCH_COVER_IMAGE = "img"
        const val BOOK_JSON = "script[type=application/ld+json]"
        const val DETAIL_READY_MARKER = "detail__header-detail__title"

        const val DETAIL_TITLE = "h1.detail__header-detail__title"
        const val DETAIL_AUTHOR = "a.detail__header-detail__author-link"
        const val DETAIL_LINE = "p.detail__header-detail__line"
        const val DETAIL_COVER = "img.detail__header-cover__img"
        const val DETAIL_STAT_ITEM = "div.item"
        const val DETAIL_STAT_LABEL = "div.label"
        const val DETAIL_STAT_VALUE = "span.value"
        const val DETAIL_STAT_UNIT = "span.unit"
        const val DETAIL_WORD_LABEL = "总字数"
        const val DETAIL_ID_REGEX = "/book/(\\d+)"
    }

    object Ciweimao {
        const val SITE_KEY = "ciweimao"
        /** 实测：www 站的 get-search-book-list 路由可直接返回搜索结果（见完成说明）。 */
        const val SEARCH_URL_TEMPLATE =
            "https://www.ciweimao.com/get-search-book-list/0-0-0-0-0-0/全部/%s/1"
        const val DETAIL_URL_TEMPLATE = "https://www.ciweimao.com/book/%s"

        const val SEARCH_ITEM = "div.rank-book-list li[data-book-id]"
        const val SEARCH_TITLE = "p.tit a"
        const val SEARCH_AUTHOR = "p a[href*=reader]"
        const val SEARCH_COVER = "a.cover img"
        const val SEARCH_WORD_COUNT_ATTR = "data-total-word-count"

        const val DETAIL_TITLE = "h1.title"
        const val DETAIL_AUTHOR = "h1.title span a"
        const val DETAIL_STATUS = "p.update-state"
        const val DETAIL_GRADE = "p.book-grade"
        const val DETAIL_INTRO = "div.book-desc"
        const val DETAIL_COVER = "div.cover img"
        const val DETAIL_ID_REGEX = "/book/(\\d+)"
        const val WORD_COUNT_REGEX = "总字数[：:]\\s*([0-9]+)"
    }

    object Feiloo {
        const val SITE_KEY = "faloo"
        /** 实测入口：首页搜索框的 SearchBook() 会跳到这个路由（t=1 按书名搜索）。 */
        const val SEARCH_URL_TEMPLATE = "https://b.faloo.com/l/0/1.html?t=1&k=%s"
        const val DETAIL_URL_TEMPLATE = "https://b.faloo.com/%s.html"

        const val SEARCH_ITEM = "#BookContent .TwoBox02_02, div.FiveBox_02"
        const val SEARCH_TITLE = ".TwoBox02_08 h1 a, div.FiveBox_05 a"
        const val SEARCH_AUTHOR = ".TwoBox02_09 a[href*='t=2'], div.FiveBox_07 a[href*='t=2']"
        const val SEARCH_COVER = ".TwoBox02_03 img, div.FiveBox_03 img"

        const val DETAIL_TITLE = "h1#novelName"
        const val DETAIL_AUTHOR = "div.T-L-O-Z-Box1 a[href*='t=2']"
        const val DETAIL_INTRO = "div.T-L-T-C-Box1"
        const val DETAIL_COVER = "div.T-L-T-Img img"
        const val DETAIL_WORD_ITEM = "div.T-R-Md-Bobx1"
        const val DETAIL_WORD_DIGITS = "span.SZspan"
        const val DETAIL_ID_REGEX = "/(\\d+)\\.html"
    }
}

/**
 * 请求 UA（docs/02 §3.5）：
 * - 移动 UA 用于番茄/起点（与 WebView 内保持一致）；
 * - 刺猬猫/飞卢的搜索与详情是 PC 站路由，必须用桌面 UA，否则会被重定向到没有搜索入口的移动站。
 * 只做 UA 内容协商，不伪造 Referer、不规避站点拦截。
 */
object SiteUserAgents {
    const val MOBILE: String =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/126 Mobile Safari/537.36"

    const val DESKTOP: String =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
}
