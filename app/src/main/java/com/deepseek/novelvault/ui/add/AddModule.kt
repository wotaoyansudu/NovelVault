package com.deepseek.novelvault.ui.add

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import com.deepseek.novelvault.fetch.model.FetchError
import com.deepseek.novelvault.fetch.selectors.SiteSelectors
import com.deepseek.novelvault.fetch.site.BookFetcherRegistry
import com.deepseek.novelvault.fetch.site.FanqieFetcher
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** 添加页的 Hilt 装配（M4）。 */
@Module
@InstallIn(SingletonComponent::class)
object AddModule {

    /**
     * 番茄粘贴链接解析：从注册表里取 FanqieFetcher（只有它有 parseDetailByUrl）。
     *
     * 抽成 [FanqieLinkParser] 是为了单测能注入假实现，不必起 WebView。
     */
    @Provides
    @Singleton
    fun provideFanqieLinkParser(registry: BookFetcherRegistry): FanqieLinkParser =
        FanqieLinkParser { rawLink ->
            val fetcher = registry.forSiteKey(SiteSelectors.Fanqie.SITE_KEY) as? FanqieFetcher
                ?: throw FetchError.Parse("番茄解析器未安装")
            fetcher.parseDetailByUrl(rawLink)
        }

    @Provides
    @Singleton
    fun provideAddBookController(
        registry: BookFetcherRegistry,
        linkParser: FanqieLinkParser,
        @ApplicationContext context: Context,
    ): AddBookController = AddBookController(registry, linkParser, TitleCatalog {
        context.assets.open("title-index.tsv").bufferedReader().use { it.readText() }
    })
}
