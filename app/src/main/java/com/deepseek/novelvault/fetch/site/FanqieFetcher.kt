package com.deepseek.novelvault.fetch.site

import com.deepseek.novelvault.fetch.BookFetcher
import com.deepseek.novelvault.fetch.http.HttpPage
import com.deepseek.novelvault.fetch.http.HttpPageClient
import com.deepseek.novelvault.fetch.model.BookCandidate
import com.deepseek.novelvault.fetch.model.BookDetail
import com.deepseek.novelvault.fetch.model.FetchError
import com.deepseek.novelvault.fetch.selectors.SiteSelectors
import com.deepseek.novelvault.fetch.selectors.SiteUserAgents
import com.deepseek.novelvault.fetch.webview.FetchQueue
import com.deepseek.novelvault.fetch.webview.FetchRequest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 番茄小说适配器（docs/02 §3.3）。
 *
 * 搜索先核对官网推荐、代表作，未精确命中再查询动态搜索页。
 *
 * **失败收口（t11 修复，2026-11-26）**：番茄对「不存在的书」返回 HTTP 404 + 一个通用错误页
 * （实测 `/page/1`：404、19KB 的站点首页壳）。以前 404 会被当成「HTTP 不可用」，转而回退到
 * WebView，而 WebView 那条路一旦卡住就让抓取页长期停在栈顶（ANR）。现在：
 * 1. 404/410 直接判为「这本书不存在」的 [FetchError.Parse]，**不再回退 WebView**；
 * 2. HTTP 直取有单独上限（[directTimeoutMillis]，默认为 8s，可取消）；
 * 3. 整条详情抓取有总预算（[detailBudgetMillis]，默认 18s）：HTTP + WebView 回退 + 解析
 *    加起来不会超过它，超了按 [FetchError.Timeout] 收口。配合 [FetchQueue] 的硬截止，
 *    无效链接一定能在 20s 内回到添加页的失败态。
 */
class FanqieFetcher(
    private val queue: FetchQueue,
    private val http: HttpPageClient,
    /** 详情抓取总预算（HTTP 直取 + WebView 回退 + 解析），默认 18s。 */
    private val detailBudgetMillis: Long = DEFAULT_DETAIL_BUDGET_MS,
    /** HTTP 直取的单独上限，默认 8s；失败还要留时间给 WebView 回退。 */
    private val directTimeoutMillis: Long = DEFAULT_DIRECT_TIMEOUT_MS,
) : BookFetcher {

    override val siteKey: String = SiteSelectors.Fanqie.SITE_KEY

    private val directory = RecentResults<String, String>(8, 600)
    private val verified = RecentResults<String, BookDetail>(16, 120)

    private suspend fun desktopPage(url: String): String? {
        directory[url]?.let { return it }
        val response = requestDirect(url, SiteUserAgents.DESKTOP) ?: return null
        if (response.statusCode !in 200..299 || response.html.isBlank()) return null
        return response.html.also {
            if (it.contains("writerList") || it.contains("/page/")) directory[url] = it
        }
    }

    override suspend fun search(keyword: String): List<BookCandidate> {
        val featured = withTimeoutOrNull(5_000L) { featuredBooks(keyword) }.orEmpty()
        if (featured.any { TitleMatch.key(it.title) == TitleMatch.key(keyword) }) return featured
        val url = SiteSelectors.Fanqie.SEARCH_URL_TEMPLATE.format(SiteText.encodeKeyword(keyword))
        val candidates = try {
            val page = queue.submit(FetchRequest(url, 6_000L))
            withContext(Dispatchers.Default) {
                TitleMatch.relevant(FanqieParser.parseSearch(page.html), keyword)
            }
        } catch (error: FetchError) {
            if (featured.isEmpty()) throw error
            emptyList()
        }
        if (candidates.isEmpty() && featured.isEmpty()) throw FetchError.Empty(keyword)
        return (candidates + featured).distinctBy { it.siteBookId }
    }

    private suspend fun featuredBooks(keyword: String): List<BookCandidate> = withContext(Dispatchers.Default) {
        val homepage = desktopPage("https://fanqienovel.com/") ?: return@withContext emptyList()
        val (books, writer) = FanqieParser.featured(homepage, keyword)
        if (writer == null || books.any { it.title == keyword }) return@withContext books
        val author = desktopPage("https://fanqienovel.com/author-page/$writer") ?: return@withContext books
        for (id in FanqieParser.authorBooks(author).take(4)) {
            val url = "https://fanqienovel.com/page/$id"
            val page = requestDirect(url) ?: continue
            val book = try {
                FanqieParser.parseDetail(page.html, url)
            } catch (_: FetchError.Parse) {
                continue
            }
            if (TitleMatch.matches(book.title, keyword)) {
                verified[id] = book
                return@withContext books + BookCandidate(siteKey, id, url, book.title, book.author,
                    book.wordCount, book.status, book.coverUrl, book.intro)
            }
        }
        books
    }

    /** 仅响应用户主动补查。搜索引擎只提供编号，展示的字段全部来自官网。 */
    suspend fun supplement(keyword: String): List<BookCandidate> = withContext(Dispatchers.Default) {
        val query = SiteText.encodeKeyword("site:fanqienovel.com/page/ $keyword")
        val page = requestDirect("https://cn.bing.com/search?q=$query", SiteUserAgents.DESKTOP)
            ?: return@withContext emptyList()
        if (page.statusCode !in 200..299) return@withContext emptyList()
        val hits = mutableListOf<BookCandidate>()
        for (candidate in FanqieParser.officialLinks(page.html)) {
            val response = requestDirect(candidate.url) ?: continue
            val book = try {
                FanqieParser.parseDetail(response.html, candidate.url)
            } catch (_: FetchError.Parse) {
                continue
            }
            if (book.siteBookId != candidate.siteBookId || !TitleMatch.matches(book.title, keyword)) continue
            verified[book.siteBookId] = book
            hits += candidate.copy(title = book.title, author = book.author, wordCount = book.wordCount,
                status = book.status, coverUrl = book.coverUrl, intro = book.intro)
            if (TitleMatch.key(book.title) == TitleMatch.key(keyword)) break
        }
        hits
    }

    override suspend fun detail(candidate: BookCandidate): BookDetail =
        verified[candidate.siteBookId] ?: loadDetail(candidate.siteBookId)

    /**
     * 粘贴链接解析（M5.3 / docs/01 FR-ADD）：接受
     * `https://fanqienovel.com/page/{id}`（含尾斜杠/查询参数/追踪参数/大小写域名/子域）、
     * App 分享文案里夹带的链接，以及纯数字书籍 id。
     *
     * 非法或非番茄链接抛可读的 [FetchError.Parse]，不会崩溃、也不会发起请求。
     */
    suspend fun parseDetailByUrl(rawUrl: String): BookDetail {
        val bookId = FanqieBookLink.extractId(rawUrl)
            ?: throw FetchError.Parse(
                "不是番茄书籍链接：请粘贴 fanqienovel.com/page/{id} 形式的链接或纯数字书籍 id",
            )
        return loadDetail(bookId)
    }

    /** 详情抓取：HTTP 优先（ld+json + 页面状态），失败回退 WebView，整条路径受总预算约束。 */
    private suspend fun loadDetail(bookId: String): BookDetail {
        val url = SiteSelectors.Fanqie.DETAIL_URL_TEMPLATE.format(bookId)
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(detailBudgetMillis)

        // 1) HTTP 直取（docs/02 §3.5：移动 UA、不自动重试）。单独上限，且可取消。
        val direct = requestDirect(url)
        if (direct != null) {
            when {
                // 2) 不存在的书：番茄返回 404/410 + 通用错误页。这里必须立刻收口，
                //    绝不能回退 WebView —— 那正是 t11「抓取页不返回」的入口。
                direct.statusCode == STATUS_GONE || direct.statusCode == STATUS_NOT_FOUND ->
                    throw FetchError.Parse("番茄上没有这本书（id=$bookId），链接可能已失效")

                direct.statusCode in 200..299 -> {
                    try {
                        return parseDetail(direct.html, url)
                    } catch (parse: FetchError.Parse) {
                        // 200 但解析不出契约字段（站点对非浏览器 UA 返回空壳/风控页）：
                        // 剩下预算内交给 WebView 再试一次，超出预算就按 Parse 收口。
                        if (remainingMillis(deadline) < MIN_WEBVIEW_BUDGET_MS) throw parse
                    }
                }
                // 其余状态码（403/429/503/5xx）：留给 WebView 回退。
            }
        }

        // 3) WebView 回退：只在剩余预算内尝试，绝不无限等待。
        val remaining = remainingMillis(deadline)
        if (remaining < MIN_WEBVIEW_BUDGET_MS) throw FetchError.Timeout()

        val page = withTimeoutOrNull(remaining) {
            queue.submit(FetchRequest(url, minOf(FetchRequest.DEFAULT_TIMEOUT_MS, remaining)))
        } ?: throw FetchError.Timeout()

        return parseDetail(page.html, page.url.ifBlank { url })
    }

    /** HTTP 直取：网络失败/超时都返回 null，由调用方决定是否回退 WebView。 */
    private suspend fun requestDirect(url: String, agent: String = SiteUserAgents.MOBILE): HttpPage? = try {
        withTimeoutOrNull(directTimeoutMillis) { http.get(url, agent) }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Throwable) {
        // 网络失败（IOException / DNS / 站点重置）：交给 WebView 回退。
        null
    }

    private suspend fun parseDetail(html: String, url: String): BookDetail =
        withContext(Dispatchers.Default) { FanqieParser.parseDetail(html, url) }

    private fun remainingMillis(deadlineNanos: Long): Long =
        TimeUnit.NANOSECONDS.toMillis(deadlineNanos - System.nanoTime())

    companion object {
        /** 详情抓取总预算：无效链接必须 ≤20s 回到添加页（t11 验收），这里留 2s 余量。 */
        const val DEFAULT_DETAIL_BUDGET_MS: Long = 18_000L

        /** HTTP 直取上限：服务端渲染页通常 <1s，8s 足够；失败还有 WebView 兜底。 */
        const val DEFAULT_DIRECT_TIMEOUT_MS: Long = 8_000L

        /** 回退 WebView 至少要剩这么多预算才有意义（再少就是空跑一趟）。 */
        const val MIN_WEBVIEW_BUDGET_MS: Long = 1_500L

        private const val STATUS_NOT_FOUND = 404
        private const val STATUS_GONE = 410
    }
}
