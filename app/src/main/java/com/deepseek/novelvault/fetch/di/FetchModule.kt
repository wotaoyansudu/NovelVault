package com.deepseek.novelvault.fetch.di

import android.content.Context
import com.deepseek.novelvault.fetch.BookFetcher
import com.deepseek.novelvault.fetch.http.HttpPageClient
import com.deepseek.novelvault.fetch.http.OkHttpPageClient
import com.deepseek.novelvault.fetch.site.BookFetcherRegistry
import com.deepseek.novelvault.fetch.site.CiweimaoFetcher
import com.deepseek.novelvault.fetch.site.FanqieFetcher
import com.deepseek.novelvault.fetch.site.FeilooFetcher
import com.deepseek.novelvault.fetch.site.QidianFetcher
import com.deepseek.novelvault.fetch.site.SfacgFetcher
import com.deepseek.novelvault.fetch.webview.FetchQueue
import com.deepseek.novelvault.fetch.webview.PageLoader
import com.deepseek.novelvault.fetch.webview.WebViewHost
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton

/** 抓取子系统的 Hilt 装配：MQ、WebView、HTTP 与五站适配器（M5.2）。 */
@Module
@InstallIn(SingletonComponent::class)
object FetchModule {

    @Provides
    @Singleton
    fun providePageLoader(@ApplicationContext context: Context): PageLoader = WebViewHost(context)

    /** 全局唯一的抓取队列：并发 1、FIFO（docs/02 §7）；随进程存活。 */
    @Provides
    @Singleton
    fun provideFetchQueue(pageLoader: PageLoader): FetchQueue = FetchQueue(pageLoader)

    @Provides
    @Singleton
    fun provideHttpPageClient(): HttpPageClient = OkHttpPageClient()

    @Provides
    @Singleton
    @IntoSet
    fun provideFanqieFetcher(queue: FetchQueue, http: HttpPageClient): BookFetcher =
        FanqieFetcher(queue, http)

    @Provides
    @Singleton
    @IntoSet
    fun provideQidianFetcher(queue: FetchQueue): BookFetcher = QidianFetcher(queue)

    @Provides
    @Singleton
    @IntoSet
    fun provideCiweimaoFetcher(http: HttpPageClient): BookFetcher = CiweimaoFetcher(http)

    @Provides
    @Singleton
    @IntoSet
    fun provideSfacgFetcher(http: HttpPageClient): BookFetcher = SfacgFetcher(http)

    @Provides
    @Singleton
    @IntoSet
    fun provideFeilooFetcher(http: HttpPageClient): BookFetcher = FeilooFetcher(http)

    @Provides
    @Singleton
    fun provideBookFetcherRegistry(fetchers: Set<@JvmSuppressWildcards BookFetcher>): BookFetcherRegistry =
        BookFetcherRegistry(fetchers)
}
