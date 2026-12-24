package com.deepseek.novelvault.ui.add

import com.deepseek.novelvault.fetch.site.FanqieFetcher
import com.deepseek.novelvault.fetch.site.RecentResults
import com.deepseek.novelvault.fetch.site.TitleMatch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import com.deepseek.novelvault.data.model.NovelDraft
import com.deepseek.novelvault.fetch.BookFetcher
import com.deepseek.novelvault.fetch.model.BookCandidate
import com.deepseek.novelvault.fetch.model.BookDetail
import com.deepseek.novelvault.fetch.model.FetchError
import com.deepseek.novelvault.fetch.site.BookFetcherRegistry
import kotlin.coroutines.cancellation.CancellationException

/** 番茄粘贴链接解析（抽成接口：单测不必构造真 FanqieFetcher + WebView）。 */
fun interface FanqieLinkParser {
    suspend fun parse(rawLink: String): BookDetail
}

/** 搜索结果：合并后的候选；[failure] 只在「一条都没有」时非空，UI 直接展示失败态。 */
data class SearchOutcome(
    val candidates: List<BookCandidate>,
    val failure: AddFailure? = null,
)

/** 候选 → 预填草稿；[failure] 非空表示详情没取到、draft 是候选级降级预填（仍可手改保存）。 */
data class PrefillOutcome(
    val draft: NovelDraft,
    val failure: AddFailure? = null,
)

/**
 * 添加页的网络部分（纯逻辑，无 Compose/Android 依赖，单测覆盖）。
 *
 * 只做三件事：按来源跑搜索并合并候选、把候选/链接解析成 [NovelDraft]。
 * 失败一律翻译成 [AddFailure]（文案 + 出口），不把异常漏给 UI。
 */
class AddBookController(
    private val registry: BookFetcherRegistry,
    private val linkParser: FanqieLinkParser,
    private val catalog: TitleCatalog = TitleCatalog { "" },
) {

    /*
     * 按 [choice] 搜索书名。
     *
     * - 「全部来源」按来源顺序合并各站查询，某站没搜到（[FetchError.Empty]）不算失败；
     * - 有任意结果就返回候选（部分站点失败不影响结果），一条都没有才给 [SearchOutcome.failure]。
     */
    private val searches = RecentResults<Pair<String, String>, List<BookCandidate>>(32, 120)
    private val details = RecentResults<Pair<String, String>, BookDetail>(32, 120)

    suspend fun supplementFanqie(input: String): List<BookCandidate> {
        val keyword = TitleMatch.clean(input)
        if (keyword.length !in 2..100 || keyword.contains("://")) return emptyList()
        val fetcher = registry.forSiteKey("fanqie") as? FanqieFetcher ?: return emptyList()
        return withTimeoutOrNull(10_000L) { fetcher.supplement(keyword) }.orEmpty()
    }

    suspend fun search(
        choice: AddSourceChoice,
        keyword: String,
        onPartial: (List<BookCandidate>) -> Unit = {},
    ): SearchOutcome {
        val trimmed = TitleMatch.clean(keyword)
        if (trimmed.isBlank()) return SearchOutcome(emptyList(), AddFailures.fromError(
            error = FetchError.Empty(trimmed), mode = AddBookMode.SEARCH, sourceName = "", keyword = trimmed,
        ))
        val completed = mutableMapOf<String, SiteSearchResult>()
        val targets = AddBookModes.searchTargets(choice)
        val indexed = catalog.find(targets, trimmed)
        if (indexed.isNotEmpty()) onPartial(CandidateMerger.merge(indexed, trimmed))
        val query = TitleMatch.key(trimmed)
        val outcomes = coroutineScope {
            targets.mapNotNull { siteKey ->
                val fetcher = registry.forSiteKey(siteKey) ?: return@mapNotNull null
                async {
                    try {
                        val key = siteKey to trimmed
                        val hits = searches[key] ?: withTimeoutOrNull(12_000L) {
                            val exact = indexed.firstOrNull { it.siteKey == siteKey }?.candidates
                                ?.singleOrNull { TitleMatch.key(it.title) == query }
                            if (siteKey == "fanqie" && exact != null && query.length > 1) {
                                val book = fetcher.detail(exact)
                                if (book.siteBookId != exact.siteBookId || TitleMatch.key(book.title) != query) {
                                    throw FetchError.Parse("作品信息不匹配")
                                }
                                details[siteKey to book.siteBookId] = book
                                listOf(exact.copy(author = book.author ?: exact.author, wordCount = book.wordCount,
                                    coverUrl = book.coverUrl, status = book.status, intro = book.intro))
                            } else {
                                fetcher.search(trimmed)
                            }
                        }?.also { if (it.isNotEmpty()) searches[key] = it } ?: throw FetchError.Timeout()
                        val result = SiteSearchResult(siteKey, hits)
                        if (targets.size > 1 && hits.isNotEmpty()) {
                            synchronized(completed) {
                                completed[siteKey] = result
                                onPartial(CandidateMerger.merge(targets.mapNotNull(completed::get) + indexed, trimmed))
                            }
                        }
                        result to null
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: FetchError.Empty) {
                        null to null
                    } catch (error: FetchError) {
                        null to AddFailures.fromError(
                            error = error, mode = AddBookMode.SEARCH,
                            sourceName = siteDisplayName(siteKey), keyword = trimmed,
                        )
                    }
                }
            }.awaitAll()
        }
        val firstFailure = outcomes.firstNotNullOfOrNull { it.second }
        val merged = CandidateMerger.merge(outcomes.mapNotNull { it.first } + indexed, trimmed)
        if (merged.isNotEmpty()) return SearchOutcome(merged)

        // 一条都没有：优先用真实失败（超时/被拦/网络/解析），否则就是「没搜到」。
        // 「全部来源」不说某个站点，避免「该站点上没搜到」这种半截话。
        val emptySourceName = if (targets.size == 1) siteDisplayName(targets.first()) else "全部来源"
        val failure = firstFailure ?: AddFailures.fromError(
            error = FetchError.Empty(trimmed),
            mode = AddBookMode.SEARCH,
            sourceName = emptySourceName,
            keyword = trimmed,
        )
        return SearchOutcome(emptyList(), failure)
    }

    /**
     * 点选候选 → 详情预填。
     *
     * 详情抓取失败时不抛异常：返回候选级降级预填 + 失败态，用户可「重试」或直接手改保存。
     */
    suspend fun prefillFromCandidate(sourceId: Long, candidate: BookCandidate): PrefillOutcome {
        val fetcher: BookFetcher? = registry.forSiteKey(candidate.siteKey)
        return try {
            val key = candidate.siteKey to candidate.siteBookId
            val detail = details[key] ?: fetcher?.detail(candidate) ?: throw FetchError.Parse("该来源没有抓取适配器")
            if (detail.siteBookId != candidate.siteBookId) throw FetchError.Parse("作品编号不匹配")
            if (candidate.siteKey in setOf("ciweimao", "faloo", "fanqie") && candidate.title.isNotBlank() &&
                TitleMatch.key(detail.title) != TitleMatch.key(candidate.title)) {
                throw FetchError.Parse("搜索结果与详情书名不一致")
            }
            details[key] = detail
            val merged = detail.copy(
                author = detail.author ?: candidate.author,
                coverUrl = detail.coverUrl ?: candidate.coverUrl,
                wordCount = detail.wordCount ?: candidate.wordCount,
                status = detail.status ?: candidate.status,
                intro = detail.intro ?: candidate.intro,
            )
            PrefillOutcome(DraftPrefill.fromDetail(merged, sourceId))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: FetchError) {
            PrefillOutcome(
                draft = DraftPrefill.fromCandidate(candidate, sourceId),
                failure = AddFailures.fromError(
                    error = error,
                    mode = if (candidate.title.isBlank()) AddBookMode.PASTE_LINK else AddBookMode.SEARCH,
                    sourceName = siteDisplayName(candidate.siteKey),
                    keyword = candidate.title,
                ),
            )
        }
    }

    /** 番茄粘贴链接 → 详情预填（非法链接由 UI 先用 FanqieBookLink 本地拦掉，不发请求）。 */
    suspend fun prefillFromLink(sourceId: Long, rawLink: String): NovelDraft {
        val detail = try {
            linkParser.parse(rawLink.trim())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: FetchError) {
            throw error
        }
        return DraftPrefill.fromDetail(detail, sourceId)
    }
}
